package za.co.screenwise.core.match;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.LexiconLoader;
import za.co.screenwise.core.data.MatchMode;
import za.co.screenwise.core.normalise.DefaultNormaliser;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;
import za.co.screenwise.core.vocab.VocabularyIndex;

/**
 * A lexicon of 50,000 synthetic entries builds in seconds, and matching every candidate of a 100
 * code point name fits the matching budget of docs/design/14-stack-deployment.md (1 to 2 ms for
 * restricted names and lexicon together) after warm-up. The numbers go to the Surefire report
 * through {@link TestReporter}; the JMH benchmark is T-038's.
 */
class LexiconMatcherTimingTest {

    private static final int ENTRIES = 50_000;

    private static final int FUZZY_ENTRIES = 2_000;

    private static final List<MatchMode> FUZZY_MODES =
            List.of(MatchMode.WHOLE_WORD, MatchMode.PREFIX, MatchMode.STEM, MatchMode.ANYWHERE);

    /**
     * Half the stage's upper budget, leaving the other half to the restricted-name matcher. The
     * build has no latency budget (it runs on reload, off the hot path); its bound only catches a
     * super-linear regression.
     */
    private static final double MATCH_BUDGET_MICROS = 1_000;

    private static final double BUILD_BOUND_SECONDS = 30;

    /**
     * How much slower than the ordinary name a pathological input may be. Measured up to about 20
     * times (the most-expanding input against the anywhere lexicon: Greek folds to Latin, so the
     * alphabet filter lets it through, and it fans out to 16 candidates); set above that.
     */
    private static final double PATHOLOGICAL_FACTOR = 40;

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

    /**
     * T-022: 2,000 of the entries allow edits, each at the largest tolerance the loader lets its
     * length carry (2 from 10 code points), with random spellings of 6 to 12 letters and the four
     * modes in turn. Three inputs: an ordinary name, a name of near misses, and the worst case for
     * the floating tries, one word of 100 code points made of near misses. Mean and p99 are
     * reported; p99 must fit the share.
     */
    @Test
    void twoThousandFuzzyEntriesMatchWithinBudget(TestReporter reporter) {
        long started = System.nanoTime();
        LexiconMatcher matcher = fuzzyMatcher(false);
        double buildSeconds = (System.nanoTime() - started) / 1e9;

        String ordinary = "Riverbank Runners Club Soweto Burial Society Stokvel Masakhane Group";
        String nearMisses = nearMiss(3) + " " + term(7) + " riverbank " + nearMiss(40) + " runners club burial society "
                + nearMiss(900) + " zzb4d";
        StringBuilder word = new StringBuilder();
        for (int k = 0; word.length() < 100; k++) {
            word.append(nearMiss(k * 37));
        }
        String oneWord = word.substring(0, 100);
        reporter.publishEntry("lexicon.fuzzy.buildSeconds.50000", String.format("%.2f", buildSeconds));
        for (Map.Entry<String, String> named : Map.of(
                        "ordinary", ordinary, "nearMisses", nearMisses, "oneWord", oneWord)
                .entrySet()) {
            String label = named.getKey();
            String input = named.getValue();
            List<NormalisedText> candidates = normaliser.normalise(input);
            List<LexiconMatch> matches = matcher.match(candidates);
            if (!label.equals("ordinary")) {
                assertThat(matches).extracting(LexiconMatch::distance).contains(1);
            }
            double[] micros = timesMicros(matcher, candidates, 5_000);
            reporter.publishEntry("lexicon.fuzzy." + label + ".codePoints", String.valueOf(input.length()));
            reporter.publishEntry("lexicon.fuzzy." + label + ".candidates", String.valueOf(candidates.size()));
            reporter.publishEntry("lexicon.fuzzy." + label + ".meanMicros", String.format("%.1f", mean(micros)));
            reporter.publishEntry("lexicon.fuzzy." + label + ".p99Micros", String.format("%.1f", p99(micros)));
            assertThat(p99(micros))
                    .as("p99 microseconds to match %s, %d candidates", label, candidates.size())
                    .isLessThan(MATCH_BUDGET_MICROS);
        }
    }

    /**
     * The inputs the budget does not promise, bounded instead relative to the ordinary name, as
     * NormalisationTimingTest bounds its pathological input: wall-clock numbers for them vary
     * several-fold between machines, and the bound guards against a super-linear regression, not
     * against machine speed. Two lexicons: the mixed one above, and 2,000 anywhere entries at
     * tolerance 2, the most the loader allows and the costliest walk. Four inputs: one word of 100
     * near misses of the anywhere lexicon; the 100 code points with the longest NFKD forms; and 100
     * code points that NFKD expands, either into Latin
     * letters (about 300 in one word, so the floating tries walk a long row) or into Arabic letters
     * (1,800; confusable folding turns several into ASCII, so the alphabet filter lets them through).
     * The first input is still 100 code points, so it must also fit the budget itself.
     */
    @Test
    void pathologicalInputsStayWithinALinearBound(TestReporter reporter) {
        String ordinary = "Riverbank Runners Club Soweto Burial Society Stokvel Masakhane Group";
        StringBuilder word = new StringBuilder();
        for (int k = 0; word.length() < 100; k++) {
            String term = ANYWHERE_TERMS.get(k * 37 % FUZZY_ENTRIES);
            word.append(term, 0, term.length() - 1).append('x');
        }
        StringBuilder latin = new StringBuilder();
        for (int k = 0; k < 100; k++) {
            latin.appendCodePoint(EXPANDING_LATIN[k % EXPANDING_LATIN.length]);
        }
        Map<String, String> inputs = Map.of(
                "anywhereWord", word.substring(0, 100),
                "expandingLatin", latin.toString(),
                "expandingArabic", "\ufdfa".repeat(100),
                "mostExpanding", new String(MOST_EXPANDING, 0, MOST_EXPANDING.length));
        for (boolean anywhere : new boolean[] {false, true}) {
            LexiconMatcher matcher = fuzzyMatcher(anywhere);
            String lexicon = anywhere ? "anywhere2" : "mixed";
            double baseline = mean(timesMicros(matcher, normaliser.normalise(ordinary), 5_000));
            reporter.publishEntry("lexicon.fuzzy." + lexicon + ".ordinary.meanMicros", String.format("%.1f", baseline));
            for (Map.Entry<String, String> named : inputs.entrySet()) {
                List<NormalisedText> candidates = normaliser.normalise(named.getValue());
                double[] micros = timesMicros(matcher, candidates, 1_000);
                String label = "lexicon.fuzzy." + lexicon + "." + named.getKey();
                reporter.publishEntry(label + ".candidates", String.valueOf(candidates.size()));
                reporter.publishEntry(label + ".meanMicros", String.format("%.1f", mean(micros)));
                reporter.publishEntry(label + ".p99Micros", String.format("%.1f", p99(micros)));
                assertThat(mean(micros))
                        .as("%s relative to the ordinary name (%.1f µs)", label, baseline)
                        .isLessThan(PATHOLOGICAL_FACTOR * baseline);
                if (named.getKey().equals("anywhereWord")) {
                    assertThat(p99(micros)).as("p99 microseconds for %s", label).isLessThan(MATCH_BUDGET_MICROS);
                }
            }
        }
    }

    /** 48,000 exact entries and 2,000 fuzzy ones: the mixed lexicon, or anywhere entries at tolerance 2. */
    private LexiconMatcher fuzzyMatcher(boolean anywhere) {
        List<LexiconEntry> entries = new ArrayList<>(ENTRIES);
        for (int i = 0; i < ENTRIES - FUZZY_ENTRIES; i++) {
            entries.add(entry(i));
        }
        for (int i = 0; i < FUZZY_ENTRIES; i++) {
            entries.add(anywhere ? anywhereEntry(i) : fuzzyEntry(i));
        }
        return LexiconMatcher.build(entries, normaliser, VocabularyIndex.build(List.of(), normaliser));
    }

    private static LexiconEntry anywhereEntry(int i) {
        return new LexiconEntry(
                "LEX-zf-" + i,
                ANYWHERE_TERMS.get(i),
                List.of(),
                List.of("zu"),
                Category.HATE_SPEECH,
                Optional.of(TargetGroup.RACE),
                Severity.SEVERE,
                MatchMode.ANYWHERE,
                2,
                List.of(),
                EntryStatus.ACTIVE,
                "synthetic fixture",
                "");
    }

    /** One substitution in the middle of fuzzy term {@code i}. */
    private static String nearMiss(int i) {
        String term = fuzzyTerm(i % FUZZY_ENTRIES);
        int middle = term.length() / 2;
        char swapped = term.charAt(middle) == 'x' ? 'y' : 'x';
        return term.substring(0, middle) + swapped + term.substring(middle + 1);
    }

    private static double[] timesMicros(LexiconMatcher matcher, List<NormalisedText> candidates, int iterations) {
        int sink = 0;
        for (int i = 0; i < iterations; i++) {
            sink += matcher.match(candidates).size();
        }
        double[] micros = new double[iterations];
        for (int i = 0; i < iterations; i++) {
            long started = System.nanoTime();
            sink += matcher.match(candidates).size();
            micros[i] = (System.nanoTime() - started) / 1_000.0;
        }
        // Keeps the calls from being optimised away; an input with no match still yields a list.
        assertThat(sink).isNotNegative();
        return micros;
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

    /** Random spellings of 6 to 12 letters, fixed by the seed. */
    private static final List<String> FUZZY_TERMS = randomTerms(22, 6);

    /** Random spellings of 10 to 12 letters, long enough for tolerance 2. */
    private static final List<String> ANYWHERE_TERMS = randomTerms(23, 10);

    /** Compatibility letters and units NFKD writes as two to four Latin letters: ligatures, units, Roman numerals. */
    private static final int[] EXPANDING_LATIN = {
        0xFB00, 0xFB01, 0xFB02, 0xFB03, 0xFB04, 0xFB06, 0x3389, 0x3391, 0x3396, 0x338F, 0x339E, 0x33C8, 0x2177, 0x2176
    };

    /**
     * The 100 code points (outside controls and separators) whose NFKD forms are longest and hold no
     * whitespace, 4 to 7 each: Greek Extended, CJK squares and parenthesised forms. Greek folds to
     * Latin, and the input fans out to the full 16 candidates, so it is the costliest one found.
     */
    private static final int[] MOST_EXPANDING = {
        0x321D, 0x321E, 0x3307, 0x3313, 0x3315, 0x3316, 0x3319, 0x331A, 0x332B, 0x332E, 0x3332, 0x3334, 0x334A, 0x3356,
        0x33AF, 0x327C, 0x3300, 0x3302, 0x3304, 0x3317, 0x3320, 0x3321, 0x332D, 0x3336, 0x333B, 0x333D, 0x3340, 0x3347,
        0x334C, 0x3354, 0x33AE, 0x1F82, 0x1F83, 0x1F84, 0x1F85, 0x1F86, 0x1F87, 0x1F8A, 0x1F8B, 0x1F8C, 0x1F8D, 0x1F8E,
        0x1F8F, 0x1F92, 0x1F93, 0x1F94, 0x1F95, 0x1F96, 0x1F97, 0x1F9A, 0x1F9B, 0x1F9C, 0x1F9D, 0x1F9E, 0x1F9F, 0x1FA2,
        0x1FA3, 0x1FA4, 0x1FA5, 0x1FA6, 0x1FA7, 0x1FAA, 0x1FAB, 0x1FAC, 0x1FAD, 0x1FAE, 0x1FAF, 0x2057, 0x2152, 0x2167,
        0x2177, 0x247D, 0x247E, 0x247F, 0x2480, 0x2481, 0x2482, 0x2483, 0x2484, 0x2485, 0x2486, 0x2487, 0x2A0C, 0x320E,
        0x320F, 0x3210, 0x3211, 0x3212, 0x3213, 0x3214, 0x3215, 0x3216, 0x3217, 0x3218, 0x3219, 0x321A, 0x321B, 0x321C,
        0x327D, 0x3301
    };

    private static List<String> randomTerms(long seed, int shortest) {
        Random random = new Random(seed);
        List<String> terms = new ArrayList<>(FUZZY_ENTRIES);
        for (int i = 0; i < FUZZY_ENTRIES; i++) {
            StringBuilder letters = new StringBuilder();
            int length = shortest + random.nextInt(13 - shortest);
            for (int k = 0; k < length; k++) {
                letters.append((char) ('a' + random.nextInt(26)));
            }
            terms.add(letters.toString());
        }
        return terms;
    }

    private static String fuzzyTerm(int i) {
        return FUZZY_TERMS.get(i);
    }

    private static LexiconEntry fuzzyEntry(int i) {
        return new LexiconEntry(
                "LEX-zf-" + i,
                fuzzyTerm(i),
                List.of(),
                List.of("zu"),
                Category.HATE_SPEECH,
                Optional.of(TargetGroup.RACE),
                Severity.SEVERE,
                FUZZY_MODES.get(i % FUZZY_MODES.size()),
                fuzzyTerm(i).length() >= LexiconLoader.MIN_LENGTH_FOR_TOLERANCE_2 ? 2 : 1,
                List.of(),
                EntryStatus.ACTIVE,
                "synthetic fixture",
                "");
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

    /**
     * T-047: a share of the spellings carry a mark or a space, so their derived readings (without
     * marks, run together) are indexed and measured too.
     */
    private static LexiconEntry entry(int i) {
        String term = term(i);
        List<String> variants = new ArrayList<>();
        if (i % 5 == 0) {
            variants.add(term + "s");
        }
        if (i % 7 == 1) {
            variants.add(term + "ô");
        } else if (i % 7 == 2) {
            variants.add(term + " bend");
        }
        List<String> phrases = new ArrayList<>();
        if (i % 10 == 0) {
            phrases.add(term + " vibe");
        } else if (i % 10 == 5) {
            phrases.add(term + " vïbe");
        }
        return new LexiconEntry(
                "LEX-zz-" + i,
                term,
                variants,
                List.of("zu"),
                Category.INSULT,
                Optional.empty(),
                Severity.MEDIUM,
                MODES[i % MODES.length],
                0,
                phrases,
                EntryStatus.ACTIVE,
                "synthetic fixture",
                "");
    }
}
