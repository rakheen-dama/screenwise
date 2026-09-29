package za.co.screenwise.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import za.co.screenwise.core.data.MatchMode;
import za.co.screenwise.core.engine.ScreeningRequest;
import za.co.screenwise.core.engine.ScreeningResult;
import za.co.screenwise.core.engine.TextType;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.engine.Versions;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.testsupport.GroupNameCorpus;
import za.co.screenwise.core.testsupport.ReferenceData;
import za.co.screenwise.core.testsupport.StressInputs;

/**
 * The engine at the reference data size ({@link ReferenceData}; ADR 0003: memory "must be
 * measured"): 50,000 synthetic lexicon entries, 2,000 of them fuzzy, 1,000 restricted names and 2
 * million vocabulary tokens. The retained heap of one snapshot, the engine's latency on a 100 code
 * point name after warm-up, and screening while a second snapshot of that size is built and swapped
 * in. Numbers go to the Surefire report through {@link TestReporter} and to {@code
 * target/measurements/}, which CI keeps. The latency benchmarks over a corpus of names are in
 * {@code core.perf} (T-038); this test's bound runs in every build.
 */
class EngineSnapshotScaleTest {

    /** The engine's share of the first call's 50 ms (docs/design/14-stack-deployment.md; T-026). */
    private static final double P99_BUDGET_MILLIS = 5;

    /**
     * About twice the 58 MB measured (the vocabulary's arrays are 32 MB, the lexicon's automaton and
     * tries most of the rest), so it catches a structure that grows per entry or per token without
     * failing on the noise of measuring heap after {@code System.gc()}.
     */
    private static final long HEAP_BOUND_BYTES = 128L * 1_048_576;

    /** A HIGH term only the first snapshot has, so its answers differ from the second's. */
    private static final String PROBE = "zzprobeterm";

    /** Generated before the heap baseline is taken, so the retained bytes are the snapshot's alone. */
    private static final List<String> VOCABULARY = ReferenceData.vocabulary();

    /** Read only here, for the same reason: generated before the baseline. */
    @SuppressWarnings("unused")
    private static final List<String> FUZZY_TERMS = ReferenceData.fuzzyTerms();

    private static EngineSnapshot reference;
    private static long retainedBytes;
    private static double buildSeconds;

    /** Where the numbers are kept for CI's artefacts: Surefire drops {@link TestReporter} entries. */
    private static final Path MEASUREMENTS = Path.of("target", "measurements", "engine-snapshot-scale.properties");

    private static final Map<String, String> MEASURED = new ConcurrentSkipListMap<>();

    @BeforeAll
    static void buildTheReferenceSnapshot() {
        long before = usedAfterGc();
        long started = System.nanoTime();
        reference = snapshot(1, true);
        buildSeconds = (System.nanoTime() - started) / 1e9;
        retainedBytes = usedAfterGc() - before;
    }

    @Test
    void oneSnapshotOfTheReferenceDataFitsItsBound(TestReporter reporter) {
        publish(reporter, "snapshot.retainedMegabytes", megabytes(retainedBytes));
        publish(reporter, "snapshot.buildSeconds", String.format("%.2f", buildSeconds));

        assertThat(reference.vocabulary().size()).isEqualTo(ReferenceData.TOKENS);
        assertThat(retainedBytes).isPositive().isLessThan(HEAP_BOUND_BYTES);
    }

    /**
     * The benchmarks' corpus (T-038) reaches every verdict and, like the traffic the design expects,
     * settles at least 90% on the first call (design section 1: at most 10% reach REVIEW). Measured:
     * about 78% ALLOW, 15% BLOCK and 7% REVIEW.
     */
    @Test
    void theBenchmarkCorpusMixesVerdictsLikeGroupNames(TestReporter reporter) {
        int size = 4_096;
        Map<Verdict, Integer> verdicts = new EnumMap<>(Verdict.class);
        for (String name : GroupNameCorpus.generate(size, 38)) {
            verdicts.merge(reference.screen(request(name)).verdict(), 1, Integer::sum);
        }
        publish(reporter, "corpus.verdicts", verdicts.toString());

        assertThat(verdicts.getOrDefault(Verdict.ALLOW, 0)).isGreaterThan(size * 70 / 100);
        assertThat(verdicts.getOrDefault(Verdict.BLOCK, 0)).isGreaterThan(size * 5 / 100);
        assertThat(verdicts.getOrDefault(Verdict.REVIEW, 0)).isBetween(size / 100, size * 10 / 100);
    }

    @Test
    void aHundredCodePointNameScreensWithinFiveMillisecondsAtP99(TestReporter reporter) {
        ScreeningEngine engine = new ScreeningEngine(reference);
        ScreeningRequest ordinary = request(ordinaryName());
        ScreeningResult result = engine.screen(ordinary);
        // Every stage had work: an exact, a derived and a fuzzy lexicon hit, a restricted name, known and unknown
        // words.
        assertThat(result.verdict()).isEqualTo(Verdict.BLOCK);
        assertThat(result.signals()).hasSizeGreaterThanOrEqualTo(4);

        double[] ordinaryMillis = timesMillis(engine, ordinary, 20_000);
        double[] expandingMillis = timesMillis(engine, request(StressInputs.mostExpanding()), 5_000);

        publish(reporter, "engine.ordinary.meanMillis", String.format("%.3f", mean(ordinaryMillis)));
        publish(reporter, "engine.ordinary.p99Millis", String.format("%.3f", p99(ordinaryMillis)));
        publish(reporter, "engine.mostExpanding.meanMillis", String.format("%.3f", mean(expandingMillis)));
        publish(reporter, "engine.mostExpanding.p99Millis", String.format("%.3f", p99(expandingMillis)));
        assertThat(p99(ordinaryMillis))
                .as("p99 milliseconds to screen 100 code points")
                .isLessThan(P99_BUDGET_MILLIS);
    }

    /**
     * Screeners run while a second reference snapshot is built beside the first and swapped in, as a
     * reload does. Every answer comes wholly from one snapshot. Latency under load is reported, not
     * bounded: the build shares the CPU.
     */
    @Test
    void screeningGoesOnWhileASecondSnapshotIsBuiltAndSwappedIn(TestReporter reporter) throws Exception {
        ScreeningEngine engine = new ScreeningEngine(reference);
        ScreeningRequest probe = request(PROBE + " " + String.join(" ", VOCABULARY.subList(0, 4)));
        assertThat(engine.screen(probe).verdict()).isEqualTo(Verdict.BLOCK);
        int screeners = 3;
        AtomicBoolean swapped = new AtomicBoolean();
        Set<Versions> seen = ConcurrentHashMap.newKeySet();
        CountDownLatch started = new CountDownLatch(screeners);
        List<Future<Measured>> workers = new ArrayList<>();
        long builtIn;

        try (ExecutorService pool = Executors.newFixedThreadPool(screeners)) {
            for (int w = 0; w < screeners; w++) {
                workers.add(pool.submit(() -> {
                    Measured mine = new Measured();
                    started.countDown();
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(120);
                    int afterSwap = 0;
                    while (afterSwap < 2_000 && System.nanoTime() < deadline) {
                        boolean swappedBefore = swapped.get();
                        long start = System.nanoTime();
                        ScreeningResult result = engine.screen(probe);
                        mine.add((System.nanoTime() - start) / 1e6);
                        seen.add(result.versions());
                        Verdict expected = result.versions().lexicon() == 1 ? Verdict.BLOCK : Verdict.ALLOW;
                        if (result.verdict() != expected) {
                            mine.problems.add(result.versions() + " answered " + result.verdict());
                        }
                        if (swappedBefore) {
                            afterSwap++;
                        }
                    }
                    return mine;
                }));
            }
            started.await();
            long start = System.nanoTime();
            try {
                EngineSnapshot next = snapshot(2, false);
                builtIn = System.nanoTime() - start;
                engine.swap(next);
            } finally {
                // Let the screeners finish even if the build fails, or closing the pool would wait for their deadline.
                swapped.set(true);
            }
        }

        Measured all = new Measured();
        for (Future<Measured> worker : workers) {
            all.merge(worker.get());
        }
        publish(reporter, "swap.buildSeconds", String.format("%.2f", builtIn / 1e9));
        publish(reporter, "swap.screens", String.valueOf(all.count));
        publish(reporter, "swap.p99Millis", String.format("%.3f", p99(all.millis())));
        publish(
                reporter,
                "swap.maxMillis",
                String.format("%.3f", Arrays.stream(all.millis()).max().orElse(0)));
        assertThat(all.problems).as("results mixing two snapshots").isEmpty();
        assertThat(seen).containsExactlyInAnyOrder(new Versions(1, "none", 1), new Versions(2, "none", 1));
    }

    @AfterAll
    static void writeTheMeasurements() throws IOException {
        Files.createDirectories(MEASUREMENTS.getParent());
        StringBuilder lines = new StringBuilder();
        MEASURED.forEach(
                (key, value) -> lines.append(key).append('=').append(value).append('\n'));
        Files.writeString(MEASUREMENTS, lines);
    }

    private static void publish(TestReporter reporter, String key, String value) {
        reporter.publishEntry(key, value);
        MEASURED.put(key, value);
    }

    /** Latencies of one screener, kept in a growable array: boxing them would add GC to what is measured. */
    private static final class Measured {
        private double[] values = new double[1 << 16];
        private int count;
        private final List<String> problems = new ArrayList<>();

        void add(double millis) {
            if (count == values.length) {
                values = Arrays.copyOf(values, count * 2);
            }
            values[count++] = millis;
        }

        void merge(Measured other) {
            for (int i = 0; i < other.count; i++) {
                add(other.values[i]);
            }
            problems.addAll(other.problems);
        }

        double[] millis() {
            return Arrays.copyOf(values, count);
        }
    }

    private static EngineSnapshot snapshot(long version, boolean withProbe) {
        return ReferenceData.snapshot(
                version,
                withProbe
                        ? List.of(ReferenceData.entry("LEX-zz-probe", PROBE, MatchMode.WHOLE_WORD, 0, Severity.HIGH))
                        : List.of());
    }

    private static String ordinaryName() {
        String name = ReferenceData.ordinaryName();
        assertThat(name.codePointCount(0, name.length())).isEqualTo(100);
        return name;
    }

    private static ScreeningRequest request(String text) {
        return new ScreeningRequest(text, TextType.GROUP_NAME, "default");
    }

    private static double[] timesMillis(ScreeningEngine engine, ScreeningRequest request, int iterations) {
        int sink = 0;
        for (int i = 0; i < iterations; i++) {
            sink += engine.screen(request).signals().size();
        }
        double[] millis = new double[iterations];
        for (int i = 0; i < iterations; i++) {
            long started = System.nanoTime();
            sink += engine.screen(request).signals().size();
            millis[i] = (System.nanoTime() - started) / 1e6;
        }
        assertThat(sink).isNotNegative();
        return millis;
    }

    private static double mean(double[] values) {
        double sum = 0;
        for (double value : values) {
            sum += value;
        }
        return sum / values.length;
    }

    private static double p99(double[] values) {
        double[] sorted = values.clone();
        Arrays.sort(sorted);
        return sorted[(int) Math.ceil(sorted.length * 0.99) - 1];
    }

    @SuppressWarnings("SystemGc") // Measuring retained heap needs a collection on both sides.
    private static long usedAfterGc() {
        Runtime runtime = Runtime.getRuntime();
        for (int i = 0; i < 3; i++) {
            System.gc();
        }
        return runtime.totalMemory() - runtime.freeMemory();
    }

    private static String megabytes(long bytes) {
        return String.format("%.1f", bytes / 1_048_576.0);
    }
}
