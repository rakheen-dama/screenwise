package za.co.screenwise.core.perf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PerfGateTest {

    private static final PerfThresholds.Engine LIMITS = new PerfThresholds.Engine(Map.of("screen", 5.0), 0.10);

    @Test
    void aRunWithinEveryLimitPasses() {
        assertThat(PerfGate.breaches(List.of(summary("screen", 0.4, 0.100, 0.105)), LIMITS))
                .isEmpty();
    }

    @Test
    void aP99OverItsLimitIsABreach() {
        assertThat(PerfGate.breaches(List.of(summary("screen", 5.2, 0.100, 0.101)), LIMITS))
                .singleElement()
                .asString()
                .contains("screen", "p99", "5.2");
    }

    @Test
    void forksMoreThanTheSpreadApartAreABreach() {
        // 0.100 to 0.111 is 11% apart.
        assertThat(PerfGate.breaches(List.of(summary("screen", 0.4, 0.100, 0.111)), LIMITS))
                .singleElement()
                .asString()
                .contains("screen", "forks", "11");
    }

    @Test
    void aLimitWithoutItsBenchmarkIsABreach() {
        assertThat(PerfGate.breaches(List.of(summary("policy", 0.01, 0.01, 0.01)), LIMITS))
                .singleElement()
                .asString()
                .contains("screen", "not measured");
    }

    @Test
    void aSingleForkCannotShowRepeatability() {
        BenchmarkSummary oneFork = new BenchmarkSummary("screen", 0.1, 0.4, 1, 0.1, List.of(0.1));

        assertThat(PerfGate.breaches(List.of(oneFork), LIMITS))
                .singleElement()
                .asString()
                .contains("two forks");
    }

    @Test
    void theSpreadIsTheWidestGapBetweenForksOverTheSmallestMean() {
        assertThat(summary("screen", 1, 0.2, 0.25, 0.22).forkSpread()).isCloseTo(0.25, within(1e-9));
        assertThat(summary("screen", 1, 0.2, 0.2).forkSpread()).isZero();
    }

    private static BenchmarkSummary summary(String name, double p99Millis, Double... forkMeans) {
        return new BenchmarkSummary(name, 0.1, p99Millis, p99Millis * 2, 0.1, List.of(forkMeans));
    }
}
