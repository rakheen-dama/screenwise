package za.co.screenwise.core.perf;

import java.util.Collections;
import java.util.List;

/**
 * One benchmark's latency over all its forks, in milliseconds per operation (one name).
 *
 * @param name the benchmark method's name
 * @param forkMeanMillis each fork's mean; a fork is a fresh JVM, so these are independent runs
 */
public record BenchmarkSummary(
        String name,
        double p50Millis,
        double p99Millis,
        double maxMillis,
        double meanMillis,
        List<Double> forkMeanMillis) {

    public BenchmarkSummary {
        forkMeanMillis = List.copyOf(forkMeanMillis);
    }

    /** How far apart the forks' means are, as a share of the smallest; 0 with fewer than two forks. */
    public double forkSpread() {
        if (forkMeanMillis.size() < 2) {
            return 0;
        }
        double smallest = Collections.min(forkMeanMillis);
        return (Collections.max(forkMeanMillis) - smallest) / smallest;
    }
}
