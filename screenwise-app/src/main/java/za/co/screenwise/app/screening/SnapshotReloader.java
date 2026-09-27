package za.co.screenwise.app.screening;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import za.co.screenwise.app.lexicon.SnapshotData;
import za.co.screenwise.app.lexicon.SnapshotSource;
import za.co.screenwise.app.lexicon.SnapshotVersion;
import za.co.screenwise.core.EngineSnapshot;
import za.co.screenwise.core.ScreeningEngine;
import za.co.screenwise.core.SnapshotBuilder;

/**
 * Keeps the engine's snapshot at the source's {@link SnapshotVersion}: the lexicon version and the
 * version of every ACTIVE policy profile. The state machine:
 *
 * <ul>
 *   <li>CURRENT: the engine serves the version last seen in the source.
 *   <li>A check finds a different version: the data is read and built; on success it is swapped
 *       in and the state is CURRENT at the version the read returned.
 *   <li>The check or the build fails: the old snapshot keeps serving and the state is DEGRADED,
 *       naming the exception class. Every later check retries.
 *   <li>A check that succeeds and finds the loaded version clears DEGRADED.
 * </ul>
 *
 * <p>Retries take no backoff of their own: a failure is either the database being away, where a
 * check costs this thread at most the connection timeout and the poll is the cadence, or a bad row,
 * which a retry cannot fix but a curator's next activation sends a notification that must be tried
 * at once. The listener's reconnect backoff bounds how often a post-reconnect check arrives.
 *
 * <p>Owns no threads: callers decide when to check. Checks are serialised, so a notification and a
 * poll never build twice at once. Metrics: {@code screenwise.snapshot.reloads} (successful swaps),
 * {@code screenwise.snapshot.reload.failures} tagged {@code stage} (check, load or build),
 * {@code screenwise.snapshot.reload.duration} (successful rebuilds only), and the gauges
 * {@code screenwise.snapshot.age}, {@code screenwise.snapshot.check.age} (seconds since the last
 * successful check, the number to alert on) and {@code screenwise.snapshot.lexicon.version}.
 *
 * <p>A build needs the {@value ScreeningService#DEFAULT_PROFILE} profile, the one a request that
 * names none gets: a data set without it fails like a bad row, so retiring it without a successor
 * leaves the old snapshot serving instead of turning every such request into a 400.
 */
final class SnapshotReloader {

    private static final Logger log = LoggerFactory.getLogger(SnapshotReloader.class);

    /** Whether the engine serves the source's current data. */
    enum State {
        CURRENT,
        DEGRADED
    }

    /**
     * What the reloader last did.
     *
     * @param version the versions the engine serves
     * @param state whether that is the source's current version
     * @param loadedAt when that version was swapped in
     * @param lastCheckedAt when the source's version was last read successfully
     * @param lastReloadDuration how long the last successful load, build and swap took
     * @param lastFailure the exception class of the failure that caused DEGRADED
     * @param lexiconEntries how many ACTIVE lexicon entries the served snapshot holds
     */
    record Status(
            SnapshotVersion version,
            State state,
            Instant loadedAt,
            Instant lastCheckedAt,
            Duration lastReloadDuration,
            Optional<String> lastFailure,
            int lexiconEntries) {

        /** The lexicon version the engine serves. */
        long lexiconVersion() {
            return version.lexicon();
        }
    }

    private final SnapshotSource source;
    private final Clock clock;
    private final ScreeningEngine engine;
    private final Counter reloads;
    private final Counter checkFailures;
    private final Counter loadFailures;
    private final Counter buildFailures;
    private final Timer duration;
    private volatile Status status;

    private SnapshotReloader(SnapshotSource source, Clock clock, MeterRegistry meters) {
        this.source = source;
        this.clock = clock;
        Instant started = clock.instant();
        SnapshotData data = source.load();
        EngineSnapshot initial = build(data);
        Instant loaded = clock.instant();
        this.engine = new ScreeningEngine(initial);
        this.status = new Status(
                data.version(),
                State.CURRENT,
                loaded,
                loaded,
                Duration.between(started, loaded),
                Optional.empty(),
                data.lexicon().size());
        this.reloads = meters.counter("screenwise.snapshot.reloads");
        this.checkFailures = meters.counter("screenwise.snapshot.reload.failures", "stage", "check");
        this.loadFailures = meters.counter("screenwise.snapshot.reload.failures", "stage", "load");
        this.buildFailures = meters.counter("screenwise.snapshot.reload.failures", "stage", "build");
        this.duration = meters.timer("screenwise.snapshot.reload.duration");
        Gauge.builder("screenwise.snapshot.age", this, reloader -> reloader.secondsSince(reloader.status.loadedAt()))
                .baseUnit("seconds")
                .description("Seconds since the served snapshot was loaded")
                .register(meters);
        Gauge.builder(
                        "screenwise.snapshot.check.age",
                        this,
                        reloader -> reloader.secondsSince(reloader.status.lastCheckedAt()))
                .baseUnit("seconds")
                .description("Seconds since the source's version was last read; grows while the database is away")
                .register(meters);
        Gauge.builder("screenwise.snapshot.lexicon.version", this, reloader -> reloader.status.lexiconVersion())
                .description("Lexicon version the engine serves")
                .register(meters);
    }

    /**
     * Loads and builds the first snapshot. Any failure propagates: an instance without a snapshot
     * must not start.
     */
    static SnapshotReloader loadInitial(SnapshotSource source, Clock clock, MeterRegistry meters) {
        SnapshotReloader reloader = new SnapshotReloader(source, clock, meters);
        log.info(
                "Snapshot loaded: {} in {} ms",
                reloader.status.version(),
                reloader.status.lastReloadDuration().toMillis());
        return reloader;
    }

    /** The engine whose snapshot this reloader swaps. */
    ScreeningEngine engine() {
        return engine;
    }

    Status status() {
        return status;
    }

    /** Checks the source's version and rebuilds if it differs. Never throws. */
    synchronized void reloadIfChanged() {
        Status before = status;
        SnapshotVersion current;
        try {
            current = source.currentVersion();
        } catch (RuntimeException e) {
            fail(before, before.lastCheckedAt(), e, checkFailures);
            return;
        }
        Instant checked = clock.instant();
        if (current.equals(before.version())) {
            status = new Status(
                    before.version(),
                    State.CURRENT,
                    before.loadedAt(),
                    checked,
                    before.lastReloadDuration(),
                    Optional.empty(),
                    before.lexiconEntries());
            if (before.state() == State.DEGRADED) {
                log.info("Snapshot current again at {}", before.version());
            }
            return;
        }
        SnapshotData data;
        try {
            data = source.load();
        } catch (RuntimeException e) {
            fail(before, checked, e, loadFailures);
            return;
        }
        EngineSnapshot built;
        try {
            built = build(data);
        } catch (RuntimeException e) {
            fail(before, checked, e, buildFailures);
            return;
        }
        engine.swap(built);
        Instant loaded = clock.instant();
        Duration took = Duration.between(checked, loaded);
        status = new Status(
                data.version(),
                State.CURRENT,
                loaded,
                loaded,
                took,
                Optional.empty(),
                data.lexicon().size());
        reloads.increment();
        duration.record(took);
        log.info("Snapshot reloaded: {} replaces {} in {} ms", data.version(), before.version(), took.toMillis());
    }

    /** {@code checkedAt} is the last successful version read: unchanged when the check itself failed. */
    private void fail(Status before, Instant checkedAt, RuntimeException e, Counter stage) {
        String failure = e.getClass().getName();
        stage.increment();
        status = new Status(
                before.version(),
                State.DEGRADED,
                before.loadedAt(),
                checkedAt,
                before.lastReloadDuration(),
                Optional.of(failure),
                before.lexiconEntries());
        log.warn("Snapshot reload failed; still serving {}: {}", before.version(), failure);
        log.debug("Snapshot reload failure", e);
    }

    private double secondsSince(Instant instant) {
        return Duration.between(instant, clock.instant()).toMillis() / 1000.0;
    }

    private static EngineSnapshot build(SnapshotData data) {
        if (!data.version().policies().containsKey(ScreeningService.DEFAULT_PROFILE)) {
            throw new IllegalStateException("no ACTIVE policy profile named " + ScreeningService.DEFAULT_PROFILE);
        }
        return new SnapshotBuilder(data.lexiconVersion())
                .lexicon(data.lexicon())
                .restrictedNames(data.restrictedNames())
                .vocabularies(data.vocabularies())
                .profiles(data.profiles())
                .build();
    }
}
