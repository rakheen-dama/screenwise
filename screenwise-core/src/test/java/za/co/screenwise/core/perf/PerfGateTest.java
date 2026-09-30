package za.co.screenwise.core.perf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class PerfGateTest {

    private static final PerfThresholds.Engine LIMITS = new PerfThresholds.Engine(Map.of("screen", 5.0), 0.10, 0.001);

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
    void forksOfABenchmarkFasterThanTheFloorMayDifferMore() {
        // Half a microsecond is a dozen ticks of a coarse timer; 20% apart there is a tenth of a microsecond.
        BenchmarkSummary tiny = new BenchmarkSummary("screen", 0.0005, 0.002, 0.3, 0.0006, List.of(0.0005, 0.0006));

        assertThat(PerfGate.breaches(List.of(tiny), LIMITS)).isEmpty();
    }

    @Test
    void aP99AtItsLimitPassesAndAMedianAtTheFloorIsChecked() {
        assertThat(PerfGate.breaches(List.of(summary("screen", 5.0, 0.1, 0.1)), LIMITS))
                .isEmpty();
        BenchmarkSummary atFloor = new BenchmarkSummary("screen", 0.001, 0.4, 1, 0.001, List.of(0.001, 0.0012));

        assertThat(PerfGate.breaches(List.of(atFloor), LIMITS))
                .singleElement()
                .asString()
                .contains("20.0%");
    }

    @Test
    void jmhUnitsBecomeMilliseconds() {
        assertThat(PerfGate.millisPer(TimeUnit.MICROSECONDS)).isEqualTo(0.001);
        assertThat(PerfGate.millisPer(TimeUnit.NANOSECONDS)).isEqualTo(1e-6);
        assertThat(PerfGate.millisPer(TimeUnit.MILLISECONDS)).isEqualTo(1);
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
    void theSpreadIsTheWidestGapBetweenForksOverTheSmallestMedian() {
        assertThat(summary("screen", 1, 0.2, 0.25, 0.22).forkSpread()).isCloseTo(0.25, within(1e-9));
        assertThat(summary("screen", 1, 0.2, 0.2).forkSpread()).isZero();
    }

    private static BenchmarkSummary summary(String name, double p99Millis, Double... forkMedians) {
        return new BenchmarkSummary(name, forkMedians[0], p99Millis, p99Millis * 2, 0.1, List.of(forkMedians));
    }
}
