package za.co.screenwise.core.perf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.perf.PerfThresholds.Phase;

class PerfThresholdsTest {

    @Test
    void theCommittedFileStatesThePhaseOneTargets() {
        PerfThresholds thresholds = PerfThresholds.committed();

        assertThat(thresholds.engine().p99Millis())
                .containsEntry("screen", 5.0)
                .containsKeys(EngineBenchmark.NAMES.toArray(String[]::new));
        assertThat(thresholds.engine().maxForkSpread()).isEqualTo(0.10);
        // The whole engine is always checked for repeatability.
        assertThat(thresholds.engine().forkSpreadFromMillis()).isLessThan(0.01);
        assertThat(thresholds.api().p50Millis()).isEqualTo(10);
        assertThat(thresholds.api().p99Millis()).isEqualTo(50);
        assertThat(thresholds.api().maxErrors()).isZero();
        // Design section 1's capacity target: 10 a second sustained for minutes, 50 a second for a minute.
        assertThat(thresholds.api().profile())
                .contains(new Phase("burst", 50, 60))
                .anySatisfy(phase -> {
                    assertThat(phase.perSecond()).isEqualTo(10);
                    assertThat(phase.seconds()).isGreaterThanOrEqualTo(120);
                });
    }

    @Test
    void everyEngineLimitNamesABenchmarkThatExists() {
        assertThat(EngineBenchmark.NAMES)
                .containsAll(PerfThresholds.committed().engine().p99Millis().keySet());
    }

    @Test
    void aFileWithAnUnknownOrMissingFieldIsRejected() {
        String valid = """
                {"version": 1,
                 "engine": {"p99Millis": {"screen": 5}, "maxForkSpread": 0.1, "forkSpreadFromMillis": 0.001},
                 "api": {"p50Millis": 10, "p99Millis": 50, "maxErrors": 0,
                         "profile": [{"phase": "burst", "perSecond": 50, "seconds": 60}]}}
                """;
        assertThat(PerfThresholds.parse(valid).engine().p99Millis()).isEqualTo(Map.of("screen", 5.0));

        assertThatThrownBy(() -> PerfThresholds.parse(valid.replace("\"maxErrors\"", "\"maxErrorz\"")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PerfThresholds.parse(valid.replace("\"maxForkSpread\": 0.1", "\"x\": 1")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PerfThresholds.parse(valid.replace("\"version\": 1", "\"version\": 2")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void limitsMustBePositiveAndTheProfileNonEmpty() {
        assertThatThrownBy(() -> new PerfThresholds.Engine(Map.of("screen", 0.0), 0.1, 0.001))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PerfThresholds.Engine(Map.of(), 0.1, 0.001))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PerfThresholds.Engine(Map.of("screen", 5.0), 1.5, 0.001))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PerfThresholds.Engine(Map.of("screen", 5.0), 0.1, -0.001))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PerfThresholds.Api(10, 50, 0, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PerfThresholds.Api(10, 50, -1, List.of(new Phase("burst", 50, 60))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Phase("burst", 0, 60)).isInstanceOf(IllegalArgumentException.class);
    }
}
