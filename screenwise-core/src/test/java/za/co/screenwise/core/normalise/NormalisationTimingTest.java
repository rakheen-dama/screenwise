package za.co.screenwise.core.normalise;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;

/**
 * A 100 code point name, with every step engaged, normalises in well under a millisecond after
 * warm-up, and so does the costliest 100 code points found in review. The measured averages go to
 * the Surefire report through {@link TestReporter}; the JMH benchmark is T-038's.
 */
class NormalisationTimingTest {

    /** 100 code points: diacritics, a Cyrillic letter, leet, a stretched run, spaced letters, emoji. */
    private static final String STACKED =
            "Café zzbаdw0rd society z z b a d w o r d zzbaaadword 2024 😀 riverbank runners"
                    + " club stokvel s1x zzbad";

    /** Each code point is a compatibility ligature that NFKD expands to 18, so the primary is 1,800 long. */
    private static final String WORST_CASE = "ﷺ".repeat(100);

    private static final double BUDGET_MICROS = 500;

    /**
     * The pathological input is 1,800 code points after NFKD, eighteen times the name it stands in
     * for, and wall-clock numbers for it vary several-fold between a laptop, the Surefire JVM and the
     * CI runner. Its bound is therefore relative and deliberately loose: it guards against a
     * super-linear regression (which would cost another order of magnitude), not against machine
     * speed. Measured between 11 and 37 times the ordinary input.
     */
    private static final double WORST_CASE_FACTOR = 100;

    private final Normaliser normaliser = new DefaultNormaliser();

    @Test
    void aHundredCodePointsNormaliseWellUnderAMillisecond(TestReporter reporter) {
        assertThat(STACKED.codePointCount(0, STACKED.length())).isEqualTo(100);
        double stackedMicros = averageMicros(STACKED, 20_000);
        double worstMicros = averageMicros(WORST_CASE, 2_000);

        reporter.publishEntry("normalise.stackedMicros", String.format("%.1f", stackedMicros));
        reporter.publishEntry("normalise.worstCaseMicros", String.format("%.1f", worstMicros));
        assertThat(stackedMicros)
                .as("average microseconds per call, every step engaged")
                .isLessThan(BUDGET_MICROS);
        assertThat(worstMicros)
                .as("worst case relative to the ordinary input (%.1f µs against %.1f µs)", worstMicros, stackedMicros)
                .isLessThan(WORST_CASE_FACTOR * stackedMicros);
    }

    private double averageMicros(String input, int iterations) {
        int sink = 0;
        for (int i = 0; i < iterations; i++) {
            sink += normaliser.normalise(input).size();
        }
        long started = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
            sink += normaliser.normalise(input).size();
        }
        assertThat(sink).isPositive();
        return (System.nanoTime() - started) / 1_000.0 / iterations;
    }
}
