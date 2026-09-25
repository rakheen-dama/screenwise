package za.co.screenwise.core.normalise;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;

/**
 * A 100 code point name, with every step engaged, normalises in well under a millisecond after
 * warm-up. The measured average goes to the Surefire report through {@link TestReporter}; the JMH
 * benchmark is T-038's.
 */
class NormalisationTimingTest {

    /** 100 code points: diacritics, a Cyrillic letter, leet, a stretched run, spaced letters, emoji. */
    private static final String INPUT = "Café zzbаdw0rd society z z b a d w o r d zzbaaadword 2024 😀 riverbank runners"
            + " club stokvel s1x zzbad";

    private static final int WARM_UP = 20_000;
    private static final int MEASURED = 20_000;
    private static final double BUDGET_MICROS = 500;

    private final Normaliser normaliser = new DefaultNormaliser();

    @Test
    void aHundredCodePointsNormaliseWellUnderAMillisecond(TestReporter reporter) {
        assertThat(INPUT.codePointCount(0, INPUT.length())).isEqualTo(100);
        int sink = 0;
        for (int i = 0; i < WARM_UP; i++) {
            sink += normaliser.normalise(INPUT).size();
        }
        long started = System.nanoTime();
        for (int i = 0; i < MEASURED; i++) {
            sink += normaliser.normalise(INPUT).size();
        }
        double averageMicros = (System.nanoTime() - started) / 1_000.0 / MEASURED;

        reporter.publishEntry("normalise.averageMicros", String.format("%.1f", averageMicros));
        reporter.publishEntry(
                "normalise.candidates",
                String.valueOf(normaliser.normalise(INPUT).size()));
        assertThat(sink).isPositive();
        assertThat(averageMicros).as("average microseconds per call").isLessThan(BUDGET_MICROS);
    }
}
