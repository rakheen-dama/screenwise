package za.co.screenwise.app.screening;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import za.co.screenwise.app.lexicon.SnapshotData;
import za.co.screenwise.app.lexicon.SnapshotSource;
import za.co.screenwise.core.EngineSnapshot;
import za.co.screenwise.core.ScreeningEngine;
import za.co.screenwise.core.SnapshotBuilder;

/**
 * Keeps the engine's snapshot at the source's lexicon version. The state machine:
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
 * <p>Owns no threads: callers decide when to check. Checks are serialised, so a notification and a
 * poll never build twice at once.
 */
// SKELETON: completed by T-032 (backoff between retries, reload metrics, last error in /actuator/info)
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
     * @param lexiconVersion the version the engine serves
     * @param state whether that is the source's current version
     * @param loadedAt when that version was swapped in
     * @param lastFailure the exception class of the failure that caused DEGRADED
     */
    record Status(long lexiconVersion, State state, Instant loadedAt, Optional<String> lastFailure) {}

    private final SnapshotSource source;
    private final Clock clock;
    private final ScreeningEngine engine;
    private volatile Status status;

    private SnapshotReloader(SnapshotSource source, Clock clock, SnapshotData initial) {
        this.source = source;
        this.clock = clock;
        this.engine = new ScreeningEngine(build(initial));
        this.status = new Status(initial.lexiconVersion(), State.CURRENT, clock.instant(), Optional.empty());
    }

    /**
     * Loads and builds the first snapshot. Any failure propagates: an instance without a snapshot
     * must not start.
     */
    static SnapshotReloader loadInitial(SnapshotSource source, Clock clock) {
        SnapshotReloader reloader = new SnapshotReloader(source, clock, source.load());
        log.info("Snapshot loaded: lexicon version {}", reloader.status.lexiconVersion());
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
        try {
            if (source.currentVersion() == before.lexiconVersion()) {
                if (before.state() == State.DEGRADED) {
                    status = new Status(before.lexiconVersion(), State.CURRENT, before.loadedAt(), Optional.empty());
                    log.info("Snapshot current again at lexicon version {}", before.lexiconVersion());
                }
                return;
            }
            SnapshotData data = source.load();
            engine.swap(build(data));
            status = new Status(data.lexiconVersion(), State.CURRENT, clock.instant(), Optional.empty());
            log.info(
                    "Snapshot reloaded: lexicon version {} replaces {}",
                    data.lexiconVersion(),
                    before.lexiconVersion());
        } catch (RuntimeException e) {
            String failure = e.getClass().getName();
            status = new Status(before.lexiconVersion(), State.DEGRADED, before.loadedAt(), Optional.of(failure));
            log.warn("Snapshot reload failed; still serving lexicon version {}: {}", before.lexiconVersion(), failure);
            log.debug("Snapshot reload failure", e);
        }
    }

    // SKELETON: completed by T-025 (policy profiles loaded from policy_profile; the built-in default until then)
    private static EngineSnapshot build(SnapshotData data) {
        return new SnapshotBuilder(data.lexiconVersion())
                .lexicon(data.lexicon())
                .restrictedNames(data.restrictedNames())
                .vocabularies(data.vocabularies())
                .build();
    }
}
