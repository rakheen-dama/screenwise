package za.co.screenwise.core.match;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.MatchMode;
import za.co.screenwise.core.normalise.DefaultNormaliser;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.vocab.VocabularyIndex;

/**
 * A lexicon of 50,000 synthetic entries builds in seconds, and matching every candidate of a 100
 * code point name fits the matching budget of docs/design/14-stack-deployment.md (1 to 2 ms for
 * restricted names and lexicon together) after warm-up. The numbers go to the Surefire report
 * through {@link TestReporter}; the JMH benchmark is T-038's.
 */
class LexiconMatcherTimingTest {

    private static final int ENTRIES = 50_000;

    /**
     * Half the stage's upper budget, leaving the other half to the restricted-name matcher. The
     * build has no latency budget (it runs on reload, off the hot path); its bound only catches a
     * super-linear regression.
     */
    private static final double MATCH_BUDGET_MICROS = 1_000;

    private static final double BUILD_BOUND_SECONDS = 30;

    private static final MatchMode[] MODES = {
        MatchMode.WHOLE_WORD,
        MatchMode.WHOLE_WORD,
        MatchMode.WHOLE_WORD,
        MatchMode.PREFIX,
        MatchMode.STEM,
        MatchMode.ANYWHERE
    };

    private final Normaliser normaliser = new DefaultNormaliser();

    @Test
    void fiftyThousandEntriesBuildAndAHundredCodePointsMatchWithinBudget(TestReporter reporter) {
        List<LexiconEntry> entries = new ArrayList<>(ENTRIES);
        for (int i = 0; i < ENTRIES; i++) {
            entries.add(entry(i));
        }

        long started = System.nanoTime();
        LexiconMatcher matcher =
                LexiconMatcher.build(entries, normaliser, VocabularyIndex.build(List.of(), normaliser));
        double buildSeconds = (System.nanoTime() - started) / 1e9;

        // Hits in several modes, an allow-phrase, leet, spacing and stretching, and plain words.
        String input = term(7) + " " + term(0).replace('a', '4') + " pre" + term(4) + "x " + term(6) + " vibe z z "
                + term(3).substring(2) + " zzbaaad riverbank runners club burial society s1x";
        assertThat(input.codePointCount(0, input.length())).isEqualTo(100);
        List<NormalisedText> candidates = normaliser.normalise(input);
        assertThat(matcher.match(candidates)).hasSizeGreaterThanOrEqualTo(3);
        double matchMicros = averageMicros(matcher, candidates, 20_000);

        reporter.publishEntry("lexicon.buildSeconds.50000", String.format("%.2f", buildSeconds));
        reporter.publishEntry("lexicon.matchMicros.100cp", String.format("%.1f", matchMicros));
        reporter.publishEntry("lexicon.candidates", String.valueOf(candidates.size()));
        assertThat(matchMicros)
                .as("average microseconds to match %d candidates", candidates.size())
                .isLessThan(MATCH_BUDGET_MICROS);
        assertThat(buildSeconds).as("seconds to build 50,000 entries").isLessThan(BUILD_BOUND_SECONDS);
    }

    private static double averageMicros(LexiconMatcher matcher, List<NormalisedText> candidates, int iterations) {
        int sink = 0;
        for (int i = 0; i < iterations; i++) {
            sink += matcher.match(candidates).size();
        }
        long started = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
            sink += matcher.match(candidates).size();
        }
        assertThat(sink).isPositive();
        return (System.nanoTime() - started) / 1_000.0 / iterations;
    }

    /** A distinct synthetic term of 7 to 9 letters: {@code zz}, then {@code i} in base 26. */
    private static String term(int i) {
        StringBuilder letters = new StringBuilder();
        int rest = i;
        do {
            letters.append((char) ('a' + rest % 26));
            rest /= 26;
        } while (rest > 0);
        while (letters.length() < 5) {
            letters.append('q');
        }
        return "zz" + letters;
    }

    private static LexiconEntry entry(int i) {
        String term = term(i);
        return new LexiconEntry(
                "LEX-zz-" + i,
                term,
                i % 5 == 0 ? List.of(term + "s") : List.of(),
                List.of("zu"),
                Category.INSULT,
                Optional.empty(),
                Severity.MEDIUM,
                MODES[i % MODES.length],
                0,
                i % 10 == 0 ? List.of(term + " vibe") : List.of(),
                EntryStatus.ACTIVE,
                "synthetic fixture",
                "");
    }
}
