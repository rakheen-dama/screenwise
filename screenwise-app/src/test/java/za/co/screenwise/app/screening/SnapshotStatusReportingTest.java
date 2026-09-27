package za.co.screenwise.app.screening;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.info.Info;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;
import za.co.screenwise.app.lexicon.SnapshotData;
import za.co.screenwise.app.lexicon.SnapshotSource;
import za.co.screenwise.app.lexicon.SnapshotVersion;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.MatchMode;
import za.co.screenwise.core.policy.PolicyProfile;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;

/** The snapshot as {@code /actuator/health} and {@code /actuator/info} report it. */
class SnapshotStatusReportingTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-09-25T10:00:00Z"), ZoneOffset.UTC);

    private static final SnapshotProperties STRICT = properties(false);

    private boolean failVersion;
    private long version = 2;
    private List<LexiconEntry> lexicon = List.of(badword());

    private final SnapshotSource source = new SnapshotSource() {
        @Override
        public SnapshotVersion currentVersion() {
            if (failVersion) {
                throw new IllegalStateException("database unavailable");
            }
            return load().version();
        }

        @Override
        public SnapshotData load() {
            return new SnapshotData(version, lexicon, List.of(), List.of(), PolicyProfile.builtIn());
        }
    };

    private final SnapshotReloader reloader = SnapshotReloader.loadInitial(source, CLOCK, new SimpleMeterRegistry());

    private static SnapshotProperties properties(boolean allowEmptyLexicon) {
        return new SnapshotProperties(
                Duration.ofSeconds(60), Duration.ofSeconds(5), Duration.ofSeconds(60), allowEmptyLexicon);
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

    @Test
    void healthIsUpWithTheServedVersions() {
        Health health = new SnapshotHealthIndicator(reloader, STRICT).health();

        assertThat(health.getStatus()).isEqualTo(Status.UP);
        assertThat(health.getDetails())
                .containsEntry("state", "CURRENT")
                .containsEntry("lexiconVersion", 2L)
                .containsEntry("lexiconEntries", 1)
                .containsEntry("modelVersion", "none")
                .doesNotContainKey("lastFailure");
    }

    @Test
    void anEmptyLexiconIsDownByDefaultSoTheInstanceTakesNoTraffic() {
        lexicon = List.of();
        SnapshotReloader empty = SnapshotReloader.loadInitial(source, CLOCK, new SimpleMeterRegistry());

        Health health = new SnapshotHealthIndicator(empty, STRICT).health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails())
                .containsEntry("lexiconEntries", 0)
                .containsEntry("reason", SnapshotHealthIndicator.EMPTY_LEXICON);
    }

    @Test
    void anEmptyLexiconIsUpWhenThePropertyAllowsIt() {
        lexicon = List.of();
        SnapshotReloader empty = SnapshotReloader.loadInitial(source, CLOCK, new SimpleMeterRegistry());

        Health health = new SnapshotHealthIndicator(empty, properties(true)).health();

        assertThat(health.getStatus()).isEqualTo(Status.UP);
        assertThat(health.getDetails()).containsEntry("lexiconEntries", 0).doesNotContainKey("reason");
    }

    @Test
    void anEmptyLexiconIsUpOnceEntriesAreImportedAndLoaded() {
        lexicon = List.of();
        SnapshotReloader empty = SnapshotReloader.loadInitial(source, CLOCK, new SimpleMeterRegistry());
        SnapshotHealthIndicator indicator = new SnapshotHealthIndicator(empty, STRICT);
        assertThat(indicator.health().getStatus()).isEqualTo(Status.DOWN);

        lexicon = List.of(badword());
        version = 3;
        empty.reloadIfChanged();

        assertThat(indicator.health().getStatus()).isEqualTo(Status.UP);
        assertThat(indicator.health().getDetails()).containsEntry("lexiconEntries", 1);
    }

    @Test
    void aFailedReloadIsReportedAsDegradedButStaysUp() {
        failVersion = true;
        reloader.reloadIfChanged();

        Health health = new SnapshotHealthIndicator(reloader, STRICT).health();

        assertThat(health.getStatus()).isEqualTo(Status.UP);
        assertThat(health.getDetails())
                .containsEntry("state", "DEGRADED")
                .containsEntry("lastFailure", IllegalStateException.class.getName());
    }

    @Test
    void infoCarriesLexiconModelAndPolicyVersionsAndTheReloadTimesButNoFailureClass() {
        failVersion = true;
        reloader.reloadIfChanged();
        Info.Builder builder = new Info.Builder();

        new SnapshotInfoContributor(reloader).contribute(builder);

        assertThat(builder.build().getDetails())
                .containsEntry(
                        "screenwise",
                        Map.of(
                                "versions",
                                Map.of(
                                        "lexicon",
                                        2L,
                                        "model",
                                        "none",
                                        "policy",
                                        Map.of("default", 1L, "lenient", 1L, "strict", 1L)),
                                "snapshot",
                                Map.of(
                                        "state", "DEGRADED",
                                        "loadedAt", "2026-09-25T10:00:00Z",
                                        "lastCheckedAt", "2026-09-25T10:00:00Z",
                                        "lastReloadDurationMillis", 0L)));
    }
}
