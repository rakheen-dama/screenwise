package za.co.screenwise.core.perf;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.infra.BenchmarkParams;
import org.openjdk.jmh.results.BenchmarkResult;
import org.openjdk.jmh.results.RunResult;
import org.openjdk.jmh.results.format.ResultFormatType;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.RunnerException;
import org.openjdk.jmh.runner.options.Options;
import org.openjdk.jmh.runner.options.OptionsBuilder;
import org.openjdk.jmh.util.Statistics;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs {@link EngineBenchmark} and holds it to perf/thresholds.json (T-038): every benchmark's p99
 * under its limit, and its forks' medians within the allowed spread, so a run is repeatable enough to
 * catch a regression. Writes JMH's own results and a summary to the output directory and exits 1 on
 * a breach. {@code ./scripts/perf.sh engine} runs it on core's test class path.
 */
public final class PerfGate {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private PerfGate() {}

    /** Arguments: the output directory, {@code screenwise-core/target/perf} if absent. */
    public static void main(String[] args) throws IOException, RunnerException {
        Path out = Path.of(args.length > 0 ? args[0] : "screenwise-core/target/perf");
        PerfThresholds thresholds = PerfThresholds.committed();
        Files.createDirectories(out);
        Options options = new OptionsBuilder()
                .include(EngineBenchmark.class.getName() + "\\.")
                .resultFormat(ResultFormatType.JSON)
                .result(out.resolve("engine-jmh.json").toString())
                .build();
        Collection<RunResult> results = new Runner(options).run();

        List<BenchmarkSummary> summaries = new ArrayList<>();
        for (RunResult result : results) {
            summaries.add(summarise(result));
        }
        List<String> breaches = breaches(summaries, thresholds.engine());
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("machine", machine());
        report.put("benchmarks", summaries);
        report.put("breaches", breaches);
        JSON.writerWithDefaultPrettyPrinter()
                .writeValue(out.resolve("engine.json").toFile(), report);

        System.out.println();
        // Microseconds: most stages take a few, and the limits are milliseconds only because the budget is.
        System.out.printf(
                "%-10s %9s %9s %9s %12s  %s%n",
                "benchmark", "p50 µs", "p99 µs", "max µs", "p99 limit", "fork medians µs");
        for (BenchmarkSummary summary : summaries) {
            System.out.printf(
                    "%-10s %9.2f %9.2f %9.0f %9s ms  %s, %.1f%% apart%s%n",
                    summary.name(),
                    summary.p50Millis() * 1000,
                    summary.p99Millis() * 1000,
                    summary.maxMillis() * 1000,
                    thresholds.engine().p99Millis().getOrDefault(summary.name(), Double.NaN),
                    summary.forkMedianMillis().stream()
                            .map(median -> String.format("%.3f", median * 1000))
                            .toList(),
                    summary.forkSpread() * 100,
                    summary.p50Millis() < thresholds.engine().forkSpreadFromMillis() ? " (not checked: too fast)" : "");
        }
        if (!breaches.isEmpty()) {
            breaches.forEach(breach -> System.out.println("BREACH: " + breach));
            System.exit(1);
        }
        System.out.println("perf engine: OK, every p99 within its limit and the forks within "
                + Math.round(thresholds.engine().maxForkSpread() * 100) + "% where checked");
    }

    /** Everything wrong with a run against the limits; empty when it passes. */
    static List<String> breaches(List<BenchmarkSummary> summaries, PerfThresholds.Engine limits) {
        List<String> breaches = new ArrayList<>();
        limits.p99Millis().forEach((name, limit) -> {
            if (summaries.stream().noneMatch(summary -> summary.name().equals(name))) {
                breaches.add(name + ": has a limit but was not measured");
            }
        });
        for (BenchmarkSummary summary : summaries) {
            Double limit = limits.p99Millis().get(summary.name());
            if (limit != null && summary.p99Millis() > limit) {
                breaches.add(String.format(
                        "%s: p99 %.3f ms is over its limit of %s ms", summary.name(), summary.p99Millis(), limit));
            }
            if (summary.forkMedianMillis().size() < 2) {
                breaches.add(summary.name() + ": ran fewer than two forks, so repeatability is unknown");
            } else if (summary.p50Millis() >= limits.forkSpreadFromMillis()
                    && summary.forkSpread() > limits.maxForkSpread()) {
                breaches.add(String.format(
                        "%s: forks' medians are %.1f%% apart, more than %.0f%%",
                        summary.name(), summary.forkSpread() * 100, limits.maxForkSpread() * 100));
            }
        }
        return breaches;
    }

    private static BenchmarkSummary summarise(RunResult result) {
        BenchmarkParams params = Objects.requireNonNull(result.getParams(), "params");
        String benchmark = params.getBenchmark();
        double toMillis = millisPer(params.getTimeUnit());
        Statistics all = result.getPrimaryResult().getStatistics();
        List<Double> forkMedians = new ArrayList<>();
        for (BenchmarkResult fork : result.getBenchmarkResults()) {
            forkMedians.add(fork.getPrimaryResult().getStatistics().getPercentile(50) * toMillis);
        }
        return new BenchmarkSummary(
                benchmark.substring(benchmark.lastIndexOf('.') + 1),
                all.getPercentile(50) * toMillis,
                all.getPercentile(99) * toMillis,
                all.getMax() * toMillis,
                all.getMean() * toMillis,
                forkMedians);
    }

    /** Every number the gate judges passes through this, so a slip would move them all by a factor of 1,000. */
    static double millisPer(TimeUnit unit) {
        return unit.toNanos(1) / 1e6;
    }

    /** What the numbers were measured on; {@code PERF_MACHINE} names it, and on GitHub Actions it defaults to the runner. */
    private static Map<String, Object> machine() {
        Map<String, Object> machine = new LinkedHashMap<>();
        String defaultLabel = System.getenv("GITHUB_ACTIONS") != null ? "GitHub Actions runner" : "unlabelled";
        machine.put("label", Objects.requireNonNullElse(System.getenv("PERF_MACHINE"), defaultLabel));
        machine.put("os", System.getProperty("os.name") + " " + System.getProperty("os.arch"));
        machine.put("processors", Runtime.getRuntime().availableProcessors());
        machine.put("java", System.getProperty("java.vm.name") + " " + System.getProperty("java.vm.version"));
        return machine;
    }
}
