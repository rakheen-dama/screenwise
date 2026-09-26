package za.co.screenwise.app.screening;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.info.Info;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;
import za.co.screenwise.app.lexicon.SnapshotData;
import za.co.screenwise.app.lexicon.SnapshotSource;

/** The snapshot as {@code /actuator/health} and {@code /actuator/info} report it. */
class SnapshotStatusReportingTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-09-25T10:00:00Z"), ZoneOffset.UTC);

    private boolean failVersion;

    private final SnapshotSource source = new SnapshotSource() {
        @Override
        public long currentVersion() {
            if (failVersion) {
                throw new IllegalStateException("database unavailable");
            }
            return 2;
        }

        @Override
        public SnapshotData load() {
            return new SnapshotData(2, List.of(), List.of(), List.of());
        }
    };

    private final SnapshotReloader reloader = SnapshotReloader.loadInitial(source, CLOCK, new SimpleMeterRegistry());

    @Test
    void healthIsUpWithTheServedVersions() {
        Health health = new SnapshotHealthIndicator(reloader).health();

        assertThat(health.getStatus()).isEqualTo(Status.UP);
        assertThat(health.getDetails())
                .containsEntry("state", "CURRENT")
                .containsEntry("lexiconVersion", 2L)
                .containsEntry("modelVersion", "none")
                .doesNotContainKey("lastFailure");
    }

    @Test
    void aFailedReloadIsReportedAsDegradedButStaysUp() {
        failVersion = true;
        reloader.reloadIfChanged();

        Health health = new SnapshotHealthIndicator(reloader).health();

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
                                Map.of("lexicon", 2L, "model", "none", "policy", Map.of("default", 1L)),
                                "snapshot",
                                Map.of(
                                        "state", "DEGRADED",
                                        "loadedAt", "2026-09-25T10:00:00Z",
                                        "lastCheckedAt", "2026-09-25T10:00:00Z",
                                        "lastReloadDurationMillis", 0L)));
    }
}
