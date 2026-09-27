package za.co.screenwise.core.vocab;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.management.ManagementFactory;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.data.VocabularyKind;
import za.co.screenwise.core.normalise.DefaultNormaliser;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;

/**
 * Lookup allocates nothing per token: the bytes allocated by one {@code coverage} call are the same
 * for one token and for forty. Counted with the JDK's per-thread allocation counter, which HotSpot
 * keeps exactly.
 */
class VocabularyIndexAllocationTest {

    private static final int CALLS = 20_000;

    /** Less than one object per call; a {@code substring} per token would cost about 1,000 bytes here. */
    private static final double TOLERANCE_BYTES_PER_CALL = 16;

    /** Today a call allocates its counter and the result, 56 bytes; a per-call temporary shows above this. */
    private static final double BOUND_BYTES_PER_CALL = 128;

    private static final Normaliser NORMALISER = new DefaultNormaliser();

    private static final VocabularyIndex INDEX = VocabularyIndex.build(
            List.of(new BenignVocabulary(
                    VocabularyKind.WORD,
                    List.of("en"),
                    "synthetic",
                    "n/a",
                    List.of("stokvel", "club", "riverbank", "runners", "sipho", "o'brien", "🙏"))),
            NORMALISER);

    @Test
    void coverageAllocatesTheSameForOneTokenAndForForty(TestReporter reporter) {
        NormalisedText one = primary("stokvel");
        // Known, unknown, joined by parts and whole, a clitic, digits, a listed and an unlisted emoji: every path.
        NormalisedText forty =
                primary("stokvel qwxv riverbank-runners sipho's o'brien 2024 🙏 🔥 plonk club zz-qwxv ".repeat(4));
        assertThat(INDEX.coverage(forty).words()).isEqualTo(40);

        double oneBytes = bytesPerCall(one);
        double fortyBytes = bytesPerCall(forty);

        reporter.publishEntry("vocabulary.bytesPerCoverage.1token", String.format("%.1f", oneBytes));
        reporter.publishEntry("vocabulary.bytesPerCoverage.40tokens", String.format("%.1f", fortyBytes));
        assertThat(fortyBytes - oneBytes).isLessThan(TOLERANCE_BYTES_PER_CALL);
        assertThat(fortyBytes).isLessThan(BOUND_BYTES_PER_CALL);
    }

    private static double bytesPerCall(NormalisedText text) {
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        int sink = 0;
        for (int i = 0; i < CALLS; i++) {
            sink += INDEX.coverage(text).known();
        }
        long before = threads.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < CALLS; i++) {
            sink += INDEX.coverage(text).known();
        }
        long allocated = threads.getCurrentThreadAllocatedBytes() - before;
        assertThat(sink).isPositive();
        return (double) allocated / CALLS;
    }

    private static NormalisedText primary(String input) {
        return NORMALISER.normalise(input).getFirst();
    }
}
