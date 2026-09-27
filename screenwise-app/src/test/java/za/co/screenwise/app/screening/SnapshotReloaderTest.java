package za.co.screenwise.app.screening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import za.co.screenwise.app.lexicon.SnapshotData;
import za.co.screenwise.app.lexicon.SnapshotSource;
import za.co.screenwise.app.lexicon.SnapshotVersion;
import za.co.screenwise.app.screening.SnapshotReloader.State;
import za.co.screenwise.core.EngineSnapshot;
import za.co.screenwise.core.ScreeningEngine;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.MatchMode;
import za.co.screenwise.core.engine.ScreeningRequest;
import za.co.screenwise.core.engine.TextType;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.policy.PolicyProfile;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;

class SnapshotReloaderTest {

    private static final Instant T0 = Instant.parse("2026-09-25T10:00:00Z");

    private final FakeSource source = new FakeSource();
    private final MeterRegistry meters = new SimpleMeterRegistry();
    private final TickingClock clock = source.clock;

    private SnapshotReloader load() {
        return SnapshotReloader.loadInitial(source, clock, meters);
    }

    private double failures(String stage) {
        return meters.counter("screenwise.snapshot.reload.failures", "stage", stage)
                .count();
    }

    private double gauge(String name) {
        return meters.get(name).gauge().value();
    }

    private static SnapshotData data(long version, LexiconEntry... entries) {
        return new SnapshotData(version, List.of(entries), List.of(), List.of(), PolicyProfile.builtIn());
    }

    private static SnapshotData data(long version, List<PolicyProfile> profiles) {
        return new SnapshotData(version, List.of(), List.of(), List.of(), profiles);
    }

    private static SnapshotVersion versionAt(long lexicon) {
        return data(lexicon).version();
    }

    private static PolicyProfile atVersion(PolicyProfile profile, long version) {
        return new PolicyProfile(
                profile.name(), version, profile.rules(), profile.uncertainty(), profile.verifiedOwners());
    }

    private static LexiconEntry badword() {
        return new LexiconEntry(
                "LEX-zz-0001",
                "zzbadword",
                List.of(),
                List.of("en"),
                Category.PROFANITY,
                Optional.empty(),
                Severity.HIGH,
                MatchMode.WHOLE_WORD,
                0,
                List.of(),
                EntryStatus.ACTIVE,
                "synthetic fixture",
                "");
    }

    private static Verdict screen(ScreeningEngine engine, String text) {
        return engine.screen(new ScreeningRequest(text, TextType.GROUP_NAME, "default"))
                .verdict();
    }

    @Test
    void theInitialLoadServesTheSourcesDataAtItsVersion() {
        source.data = data(2, badword());

        SnapshotReloader reloader = load();

        assertThat(reloader.engine().current().lexiconVersion()).isEqualTo(2);
        assertThat(screen(reloader.engine(), "zzbadword club")).isEqualTo(Verdict.BLOCK);
        assertThat(reloader.status())
                .isEqualTo(new SnapshotReloader.Status(
                        versionAt(2), State.CURRENT, T0, T0, Duration.ZERO, Optional.empty(), 1));
    }

    @Test
    void theSnapshotServesTheSourcesProfilesAtTheirVersions() {
        source.data = data(2, List.of(atVersion(PolicyProfile.defaultProfile(), 4), PolicyProfile.strictProfile()));

        SnapshotReloader reloader = load();

        assertThat(reloader.engine().current().profiles().keySet()).containsExactlyInAnyOrder("default", "strict");
        assertThat(reloader.engine().current().profiles().get("default"))
                .isEqualTo(source.data.profiles().get(0));
        assertThat(reloader.status().version()).isEqualTo(new SnapshotVersion(2, Map.of("default", 4L, "strict", 1L)));
    }

    @Test
    void aNewPolicyVersionAloneIsBuiltAndSwappedIn() {
        source.data = data(2);
        SnapshotReloader reloader = load();
        assertThat(policyVersion(reloader.engine(), "default")).isEqualTo(1);

        source.data = data(
                2,
                List.of(
                        atVersion(PolicyProfile.defaultProfile(), 2),
                        PolicyProfile.strictProfile(),
                        PolicyProfile.lenientProfile()));
        reloader.reloadIfChanged();

        assertThat(source.loads).isEqualTo(2);
        assertThat(policyVersion(reloader.engine(), "default")).isEqualTo(2);
        assertThat(policyVersion(reloader.engine(), "strict")).isEqualTo(1);
        assertThat(reloader.status().version().policies()).containsEntry("default", 2L);
        assertThat(reloader.status().state()).isEqualTo(State.CURRENT);
        assertThat(meters.counter("screenwise.snapshot.reloads").count()).isEqualTo(1.0);
    }

    @Test
    void aRetiredProfileLeavesTheSnapshotOnReload() {
        source.data = data(2);
        SnapshotReloader reloader = load();

        source.data = data(2, List.of(PolicyProfile.defaultProfile(), PolicyProfile.strictProfile()));
        reloader.reloadIfChanged();

        assertThat(reloader.engine().current().profiles().keySet()).containsExactlyInAnyOrder("default", "strict");
    }

    @Test
    void dataWithoutTheDefaultProfileKeepsTheOldSnapshotAndDegrades() {
        source.data = data(2);
        SnapshotReloader reloader = load();
        EngineSnapshot before = reloader.engine().current();

        source.data = data(2, List.of(PolicyProfile.strictProfile(), PolicyProfile.lenientProfile()));
        reloader.reloadIfChanged();

        assertThat(reloader.engine().current()).isSameAs(before);
        assertThat(reloader.status().state()).isEqualTo(State.DEGRADED);
        assertThat(reloader.status().lastFailure()).contains(IllegalStateException.class.getName());
        assertThat(failures("build")).isEqualTo(1.0);
    }

    @Test
    void dataWithoutTheDefaultProfileFailsStartUp() {
        source.data = data(2, List.of(PolicyProfile.strictProfile()));

        assertThatThrownBy(() -> load())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("no ACTIVE policy profile named default");
    }

    private static long policyVersion(ScreeningEngine engine, String profile) {
        return engine.screen(new ScreeningRequest("stokvel", TextType.GROUP_NAME, profile))
                .versions()
                .policy();
    }

    @Test
    void aFailedInitialLoadFailsStartUp() {
        source.failLoad = true;

        assertThatThrownBy(() -> load())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("database unavailable");
    }

    @Test
    void anUnchangedVersionDoesNotRebuild() {
        source.data = data(2);
        SnapshotReloader reloader = load();
        EngineSnapshot before = reloader.engine().current();

        reloader.reloadIfChanged();

        assertThat(reloader.engine().current()).isSameAs(before);
        assertThat(source.loads).isEqualTo(1);
    }

    @Test
    void aNewerVersionIsBuiltAndSwappedIn() {
        source.data = data(2);
        SnapshotReloader reloader = load();
        assertThat(screen(reloader.engine(), "zzbadword club")).isNotEqualTo(Verdict.BLOCK);

        source.data = data(3, badword());
        reloader.reloadIfChanged();

        assertThat(reloader.engine().current().lexiconVersion()).isEqualTo(3);
        assertThat(screen(reloader.engine(), "zzbadword club")).isEqualTo(Verdict.BLOCK);
        assertThat(reloader.status().state()).isEqualTo(State.CURRENT);
    }

    @Test
    void theLoadedVersionIsTheOneTheLoadReturnedNotTheOneTheCheckSaw() {
        source.data = data(2);
        SnapshotReloader reloader = load();

        // Version 3 was current at the check; 4 landed before the load read its rows.
        source.data = data(4);
        source.versionOverride = versionAt(3);
        reloader.reloadIfChanged();

        assertThat(reloader.status().lexiconVersion()).isEqualTo(4);
        assertThat(reloader.engine().current().lexiconVersion()).isEqualTo(4);
    }

    @Test
    void aFailedRebuildKeepsTheOldSnapshotAndDegrades() {
        source.data = data(2, badword());
        SnapshotReloader reloader = load();
        EngineSnapshot before = reloader.engine().current();

        source.data = data(3);
        source.failLoad = true;
        reloader.reloadIfChanged();

        assertThat(reloader.engine().current()).isSameAs(before);
        assertThat(screen(reloader.engine(), "zzbadword club")).isEqualTo(Verdict.BLOCK);
        assertThat(reloader.status())
                .isEqualTo(new SnapshotReloader.Status(
                        versionAt(2),
                        State.DEGRADED,
                        T0,
                        T0,
                        Duration.ZERO,
                        Optional.of(IllegalStateException.class.getName()),
                        1));
        assertThat(failures("load")).isEqualTo(1.0);
        assertThat(failures("check")).isZero();
    }

    @Test
    void aFailedVersionCheckDegradesToo() {
        source.data = data(2);
        SnapshotReloader reloader = load();

        source.failVersion = true;
        reloader.reloadIfChanged();

        assertThat(reloader.status().state()).isEqualTo(State.DEGRADED);
        assertThat(reloader.status().lexiconVersion()).isEqualTo(2);
    }

    @Test
    void aFailedVersionIsRetriedAndSuccessClearsTheDegradedState() {
        source.data = data(2);
        SnapshotReloader reloader = load();
        source.data = data(3, badword());
        source.failLoad = true;
        reloader.reloadIfChanged();

        source.failLoad = false;
        reloader.reloadIfChanged();

        assertThat(reloader.status().lexiconVersion()).isEqualTo(3);
        assertThat(reloader.status().state()).isEqualTo(State.CURRENT);
        assertThat(reloader.status().lastFailure()).isEmpty();
        assertThat(screen(reloader.engine(), "zzbadword club")).isEqualTo(Verdict.BLOCK);
    }

    @Test
    void theDatabaseComingBackAtTheLoadedVersionClearsTheDegradedState() {
        source.data = data(2);
        SnapshotReloader reloader = load();
        source.failVersion = true;
        reloader.reloadIfChanged();

        source.failVersion = false;
        reloader.reloadIfChanged();

        assertThat(reloader.status().state()).isEqualTo(State.CURRENT);
        assertThat(source.loads).isEqualTo(1);
    }

    @Test
    void aSuccessfulReloadIsCountedAndTimedAndTheStatusSaysWhenAndHowLong() {
        source.data = data(2);
        SnapshotReloader reloader = load();
        source.data = data(3);
        source.loadTakes = TickingClock.TICK;
        clock.advance(Duration.ofSeconds(10));

        reloader.reloadIfChanged();

        Instant loaded = T0.plusSeconds(10).plus(TickingClock.TICK);
        assertThat(reloader.status())
                .isEqualTo(new SnapshotReloader.Status(
                        versionAt(3), State.CURRENT, loaded, loaded, TickingClock.TICK, Optional.empty(), 0));
        assertThat(meters.counter("screenwise.snapshot.reloads").count()).isEqualTo(1.0);
        assertThat(meters.timer("screenwise.snapshot.reload.duration").count()).isEqualTo(1);
        assertThat(meters.timer("screenwise.snapshot.reload.duration")
                        .totalTime(java.util.concurrent.TimeUnit.MILLISECONDS))
                .isEqualTo((double) TickingClock.TICK.toMillis());
    }

    @Test
    void aNoOpCheckRefreshesTheCheckTimeButNotTheLoadTimeOrTheTimer() {
        source.data = data(2);
        SnapshotReloader reloader = load();
        clock.advance(Duration.ofSeconds(30));

        reloader.reloadIfChanged();

        assertThat(reloader.status().loadedAt()).isEqualTo(T0);
        assertThat(reloader.status().lastCheckedAt()).isEqualTo(T0.plusSeconds(30));
        assertThat(meters.counter("screenwise.snapshot.reloads").count()).isZero();
        assertThat(meters.timer("screenwise.snapshot.reload.duration").count()).isZero();
    }

    @Test
    void eachFailureStageHasItsOwnCounterAndKeepsTheLastSuccessfulCheckTime() {
        source.data = data(2);
        SnapshotReloader reloader = load();

        source.failVersion = true;
        clock.advance(Duration.ofSeconds(5));
        reloader.reloadIfChanged();
        assertThat(failures("check")).isEqualTo(1.0);
        assertThat(reloader.status().lastCheckedAt()).isEqualTo(T0);

        source.failVersion = false;
        source.data = data(3);
        source.failLoad = true;
        clock.advance(Duration.ofSeconds(5));
        reloader.reloadIfChanged();
        assertThat(failures("load")).isEqualTo(1.0);
        // The check succeeded before the load failed, so check age says the database is reachable.
        assertThat(reloader.status().lastCheckedAt()).isEqualTo(T0.plusSeconds(10));

        source.failLoad = false;
        source.badBuild = true;
        clock.advance(Duration.ofSeconds(5));
        reloader.reloadIfChanged();
        assertThat(failures("build")).isEqualTo(1.0);
        assertThat(reloader.status().lastCheckedAt()).isEqualTo(T0.plusSeconds(15));
        assertThat(reloader.status().lastFailure()).contains(IllegalArgumentException.class.getName());
        assertThat(reloader.status().lexiconVersion()).isEqualTo(2);
        assertThat(meters.counter("screenwise.snapshot.reloads").count()).isZero();
    }

    @Test
    void theGaugesReportAgeCheckAgeAndVersion() {
        source.data = data(2);
        SnapshotReloader reloader = load();
        clock.advance(Duration.ofSeconds(90));

        assertThat(gauge("screenwise.snapshot.lexicon.version")).isEqualTo(2.0);
        assertThat(gauge("screenwise.snapshot.age")).isEqualTo(90.0);
        assertThat(gauge("screenwise.snapshot.check.age")).isEqualTo(90.0);

        reloader.reloadIfChanged();

        assertThat(gauge("screenwise.snapshot.age")).isEqualTo(90.0);
        assertThat(gauge("screenwise.snapshot.check.age")).isZero();
    }

    /** A clock that moves only when told. */
    private static final class TickingClock extends Clock {

        static final Duration TICK = Duration.ofMillis(7);

        private Instant now;

        TickingClock(Instant start) {
            this.now = start;
        }

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }
    }

    /** Serves {@code data}; can fail the version check or the load. */
    private static final class FakeSource implements SnapshotSource {

        SnapshotData data = data(1);
        TickingClock clock = new TickingClock(T0);

        @Nullable
        SnapshotVersion versionOverride;

        boolean failVersion;
        boolean failLoad;
        boolean badBuild;
        Duration loadTakes = Duration.ZERO;
        int loads;

        @Override
        public SnapshotVersion currentVersion() {
            if (failVersion) {
                throw new IllegalStateException("database unavailable");
            }
            return versionOverride != null ? versionOverride : data.version();
        }

        @Override
        public SnapshotData load() {
            if (failLoad) {
                throw new IllegalStateException("database unavailable");
            }
            loads++;
            clock.advance(loadTakes);
            if (badBuild) {
                // Version 0 passes the row mapping but the core builder rejects it.
                return new SnapshotData(
                        0, data.lexicon(), data.restrictedNames(), data.vocabularies(), data.profiles());
            }
            return data;
        }
    }
}
