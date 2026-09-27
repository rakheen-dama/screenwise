package za.co.screenwise.core.vocab;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.data.VocabularyKind;
import za.co.screenwise.core.normalise.DefaultNormaliser;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;

/**
 * Two million synthetic tokens, the size T-044's imports are expected to reach: the memory the
 * index holds, against the two alternatives the task named, and the time to cover a 100 code point
 * name. The numbers go to the Surefire report through {@link TestReporter}; the JMH benchmark is
 * T-038's.
 *
 * <ul>
 *   <li>{@code HashSet<String>}: exact, measured as the heap it retains after a collection.
 *   <li>Sorted 64-bit hashes: 8 bytes a token plus a kinds byte, but probabilistic: an unknown token
 *       whose hash collides with a listed one counts as benign, and the hash function is public.
 *   <li>This index: exact, its two arrays counted byte for byte.
 * </ul>
 */
class VocabularyIndexScaleTest {

    private static final int TOKENS = 2_000_000;

    /** Bounds a regression to a structure of objects per token, which costs about 100 bytes a token. */
    private static final long INDEX_BOUND_BYTES = 30L * TOKENS;

    /** Well inside the coverage stage's share of the Tier 1 budget (docs/design/14-stack-deployment.md). */
    private static final double COVERAGE_BUDGET_MICROS = 100;

    private final Normaliser normaliser = new DefaultNormaliser();

    @Test
    void twoMillionTokensFitInAFractionOfAHashSetAndCoverANameWithinBudget(TestReporter reporter) {
        List<String> tokens = syntheticTokens();
        long tokenChars = tokens.stream().mapToLong(String::length).sum();

        long started = System.nanoTime();
        VocabularyIndex index = VocabularyIndex.build(
                List.of(new BenignVocabulary(VocabularyKind.WORD, List.of("en"), "synthetic", "n/a", tokens)),
                normaliser);
        double buildSeconds = (System.nanoTime() - started) / 1e9;
        assertThat(index.size()).isEqualTo(TOKENS);

        long hashSetBytes = retainedBytes(() -> {
            // Its own copies: the list already holds the originals.
            Set<String> set = new HashSet<>();
            for (String token : tokens) {
                set.add(new String(token.toCharArray()));
            }
            return set;
        });
        long sortedHashBytes = 9L * TOKENS;

        // Five known tokens, a joined one, a clitic and unknown words: 100 code points.
        String input = String.join(" ", tokens.subList(0, 5)) + " " + tokens.get(5) + "-" + tokens.get(6) + " "
                + tokens.get(7) + "'s qwxvzz plonkety zzunknownword";
        input = input + " " + "x".repeat(Math.max(1, 99 - input.codePointCount(0, input.length())));
        NormalisedText primary = normaliser.normalise(input).getFirst();
        Coverage coverage = index.coverage(primary);
        assertThat(coverage.known()).isEqualTo(7);
        double coverageMicros = averageMicros(index, primary, 200_000);

        reporter.publishEntry("vocabulary.tokens", String.valueOf(TOKENS));
        reporter.publishEntry("vocabulary.averageTokenChars", String.format("%.1f", (double) tokenChars / TOKENS));
        reporter.publishEntry("vocabulary.indexMegabytes", megabytes(index.arrayBytes()));
        reporter.publishEntry("vocabulary.hashSetMegabytes", megabytes(hashSetBytes));
        reporter.publishEntry("vocabulary.sortedHashesMegabytes", megabytes(sortedHashBytes));
        reporter.publishEntry("vocabulary.buildSeconds", String.format("%.2f", buildSeconds));
        reporter.publishEntry("vocabulary.coverageMicros.100cp", String.format("%.2f", coverageMicros));
        assertThat(index.arrayBytes()).isLessThan(INDEX_BOUND_BYTES).isLessThan(hashSetBytes / 3);
        assertThat(coverageMicros).isLessThan(COVERAGE_BUDGET_MICROS);
    }

    /** Distinct lower-case tokens of 4 to 12 letters, some with a mark, from a fixed seed. */
    private static List<String> syntheticTokens() {
        SplittableRandom random = new SplittableRandom(24);
        Set<String> seen = new HashSet<>(TOKENS * 2);
        List<String> tokens = new ArrayList<>(TOKENS);
        char[] letters = new char[12];
        while (tokens.size() < TOKENS) {
            int length = 4 + random.nextInt(9);
            for (int i = 0; i < length; i++) {
                letters[i] = (char) ('a' + random.nextInt(26));
            }
            if (random.nextInt(50) == 0) {
                letters[random.nextInt(length)] = 'ŝ';
            }
            String token = new String(letters, 0, length);
            if (seen.add(token)) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    private static long retainedBytes(java.util.function.Supplier<Object> build) {
        long before = usedAfterGc();
        Object built = build.get();
        long after = usedAfterGc();
        assertThat(built).isNotNull();
        return after - before;
    }

    @SuppressWarnings("SystemGc") // Measuring retained heap needs a collection on both sides.
    private static long usedAfterGc() {
        Runtime runtime = Runtime.getRuntime();
        for (int i = 0; i < 3; i++) {
            System.gc();
        }
        return runtime.totalMemory() - runtime.freeMemory();
    }

    private static double averageMicros(VocabularyIndex index, NormalisedText primary, int iterations) {
        int sink = 0;
        for (int i = 0; i < iterations; i++) {
            sink += index.coverage(primary).known();
        }
        long started = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
            sink += index.coverage(primary).known();
        }
        double micros = (System.nanoTime() - started) / 1e3 / iterations;
        assertThat(sink).isPositive();
        return micros;
    }

    private static String megabytes(long bytes) {
        return String.format("%.1f", bytes / 1_048_576.0);
    }
}
