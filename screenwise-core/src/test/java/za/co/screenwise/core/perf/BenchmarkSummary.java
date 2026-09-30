package za.co.screenwise.core.perf;

import java.util.Collections;
import java.util.List;

/**
 * One benchmark's latency over all its forks, in milliseconds per operation (one name).
 *
 * @param name the benchmark method's name
 * @param forkMedianMillis each fork's median; a fork is a fresh JVM, so these are independent runs. The
 *     median, not the mean: a handful of collector or scheduler pauses of milliseconds among millions of
 *     operations of microseconds moved a fork's mean by over 10% (T-038), while the medians agreed within 4%
 */
public record BenchmarkSummary(
        String name,
        double p50Millis,
        double p99Millis,
        double maxMillis,
        double meanMillis,
        List<Double> forkMedianMillis) {

    public BenchmarkSummary {
        forkMedianMillis = List.copyOf(forkMedianMillis);
    }

    /** How far apart the forks' medians are, as a share of the smallest; 0 with fewer than two forks. */
    public double forkSpread() {
        if (forkMedianMillis.size() < 2) {
            return 0;
        }
        double smallest = Collections.min(forkMedianMillis);
        return (Collections.max(forkMedianMillis) - smallest) / smallest;
    }
}
