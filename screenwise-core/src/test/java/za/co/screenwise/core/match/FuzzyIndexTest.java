package za.co.screenwise.core.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.MatchMode;
import za.co.screenwise.core.normalise.DefaultNormaliser;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.normalise.Step;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

class FuzzyIndexTest {

    private static final Normaliser NORMALISER = new DefaultNormaliser();

    /** Fourteen code points, so it may carry tolerance 1 or 2. */
    private static final String TERM = "zzslurlongterm";

    private static LexiconEntry entry(String term, MatchMode mode, int tolerance) {
        return entry(term, List.of(), mode, tolerance);
    }

    private static LexiconEntry entry(String term, List<String> variants, MatchMode mode, int tolerance) {
        return new LexiconEntry(
                "LEX-zz-0002",
                term,
                variants,
                List.of("en"),
                Category.HATE_SPEECH,
                Optional.of(TargetGroup.RACE),
                Severity.SEVERE,
                mode,
                tolerance,
                List.of(),
                EntryStatus.ACTIVE,
                "synthetic fixture",
                "");
    }

    private static NormalisedText primary(String input) {
        return NORMALISER.normalise(input).getFirst();
    }

    private static NormalisedText flat(String input) {
        return NORMALISER.normalise(input).stream()
                .filter(candidate -> candidate.derivedBy(Step.FLAT))
                .findFirst()
                .orElseThrow();
    }

    /** Each hit as {@code start-end:distance}, in candidate code points. */
    private static List<String> hits(LexiconEntry entry, NormalisedText candidate) {
        List<String> found = new ArrayList<>();
        FuzzyIndex.build(List.of(entry), NORMALISER)
                .search(List.of(candidate), (searched, index, start, end, distance, wordStart, wordEnd) -> {
                    assertThat(searched).isSameAs(candidate);
                    assertThat(index).isZero();
                    assertThat(wordStart).isLessThanOrEqualTo(start);
                    assertThat(end).isLessThanOrEqualTo(wordEnd);
                    found.add(start + "-" + end + ":" + distance);
                });
        return found;
    }

    private static List<String> hits(LexiconEntry entry, String input) {
        return hits(entry, primary(input));
    }

    @Nested
    class Edits {

        @ParameterizedTest(name = "{0}")
        @CsvSource({
            "substitution, zzslurlongtirm, 0-14:1",
            "insertion, zzslurlongteerm, 0-15:1",
            "deletion, zzslurlongtrm, 0-13:1",
            "transposition, zzslurlongtrem, 0-14:1",
            "first letter, xzslurlongterm, 0-14:1",
        })
        void oneEditIsFoundAtToleranceOne(String edit, String input, String expected) {
            assertThat(hits(entry(TERM, MatchMode.WHOLE_WORD, 1), input)).containsExactly(expected);
        }

        @Test
        void twoEditsNeedToleranceTwo() {
            String twoEdits = "zzslurlongtirn";
            assertThat(hits(entry(TERM, MatchMode.WHOLE_WORD, 1), twoEdits)).isEmpty();
            assertThat(hits(entry(TERM, MatchMode.WHOLE_WORD, 2), twoEdits)).containsExactly("0-14:2");
        }

        @Test
        void threeEditsAreNeverFound() {
            assertThat(hits(entry(TERM, MatchMode.WHOLE_WORD, 2), "zzslurlungtirn"))
                    .isEmpty();
        }

        @Test
        void anExactSpellingIsLeftToTheExactMatcher() {
            assertThat(hits(entry(TERM, MatchMode.WHOLE_WORD, 2), TERM)).isEmpty();
            assertThat(hits(entry(TERM, MatchMode.ANYWHERE, 2), "pre" + TERM + "ville"))
                    .isEmpty();
        }

        @Test
        void toleranceZeroIsNotIndexed() {
            assertThat(hits(entry(TERM, MatchMode.WHOLE_WORD, 0), "zzslurlongtirm"))
                    .isEmpty();
        }

        @Test
        void aVariantIsMatchedLikeTheTerm() {
            LexiconEntry entry = entry(TERM, List.of("qqvariantspelling"), MatchMode.WHOLE_WORD, 1);
            assertThat(hits(entry, "qqvariantspellinx")).containsExactly("0-17:1");
        }

        @Test
        void eachWordIsComparedOnItsOwn() {
            assertThat(hits(entry(TERM, MatchMode.WHOLE_WORD, 1), "the zzslurlongtirm club"))
                    .containsExactly("4-18:1");
        }

        @Test
        void aSpellingOfSeveralWordsIsNotFuzzyMatched() {
            // A word never holds a space; the gap is documented in design section 5.2.
            LexiconEntry entry = entry("zzslurlong termxx", MatchMode.WHOLE_WORD, 1);
            assertThat(hits(entry, "zzslurlong termxy")).isEmpty();
            assertThat(hits(entry, "zzslurlongtermxy")).isEmpty();
        }
    }

    @Nested
    class Groups {

        @Test
        void aSecondOccurrenceInOneWordIsKept() {
            // Two near misses run together, as in a flat candidate: each is reported on its own.
            assertThat(hits(entry(TERM, MatchMode.ANYWHERE, 1), "zzslurlongtirmxxzzslurlongtarm"))
                    .containsExactly("0-14:1", "16-30:1");
        }

        @Test
        void anExactOccurrenceHidesOnlyTheAlignmentsOverlappingIt() {
            assertThat(hits(entry(TERM, MatchMode.ANYWHERE, 1), TERM + "xx" + "zzslurlongtirm"))
                    .containsExactly("16-30:1");
        }

        @Test
        void aGroupReportsItsTightestBestAlignment() {
            // Substituting the last letter and dropping it both cost one edit; the longer span covers the edit.
            assertThat(hits(entry(TERM, MatchMode.PREFIX, 1), "zzslurlongtermx"))
                    .isEmpty();
            assertThat(hits(entry(TERM, MatchMode.PREFIX, 1), "zzslurlongterx")).containsExactly("0-14:1");
            assertThat(hits(entry(TERM, MatchMode.STEM, 1), "xxzzslurlongterx")).containsExactly("2-16:1");
        }
    }

    /** Entries built from database rows never passed the loader, so the index applies its rule again. */
    @Nested
    class LoaderRule {

        @Test
        void anEntryBelowHighIsNotFuzzyMatched() {
            LexiconEntry medium = new LexiconEntry(
                    "LEX-zz-0009",
                    TERM,
                    List.of(),
                    List.of("en"),
                    Category.INSULT,
                    Optional.empty(),
                    Severity.MEDIUM,
                    MatchMode.WHOLE_WORD,
                    1,
                    List.of(),
                    EntryStatus.ACTIVE,
                    "synthetic fixture",
                    "");
            assertThat(hits(medium, "zzslurlongtirm")).isEmpty();
        }

        @Test
        void aSpellingShorterThanTheLoaderAllowsIsNotFuzzyMatched() {
            String nine = "zzslurlon";
            assertThat(hits(entry(nine, MatchMode.WHOLE_WORD, 2), "zzslurlan")).isEmpty();
            assertThat(hits(entry(nine, MatchMode.WHOLE_WORD, 1), "zzslurlan")).containsExactly("0-9:1");
            // The variant is too short for tolerance 1; the term still matches.
            LexiconEntry mixed = entry(TERM, List.of("zzslr"), MatchMode.WHOLE_WORD, 1);
            assertThat(hits(mixed, "zzslx")).isEmpty();
            assertThat(hits(mixed, "zzslurlongtirm")).containsExactly("0-14:1");
        }

        @Test
        void aToleranceAboveTwoIsRefused() {
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> FuzzyIndex.build(List.of(entry(TERM, MatchMode.WHOLE_WORD, 3)), NORMALISER));
        }
    }

    @Nested
    class Modes {

        @Test
        void wholeWordMustBeTheWholeWord() {
            assertThat(hits(entry(TERM, MatchMode.WHOLE_WORD, 1), "zzslurlongtirmville"))
                    .isEmpty();
            assertThat(hits(entry(TERM, MatchMode.WHOLE_WORD, 1), "prezzslurlongtirm"))
                    .isEmpty();
        }

        @Test
        void prefixMustStartTheWord() {
            LexiconEntry entry = entry(TERM, MatchMode.PREFIX, 1);
            assertThat(hits(entry, "zzslurlongtirmville")).containsExactly("0-14:1");
            assertThat(hits(entry, "zzslurlongtirm")).containsExactly("0-14:1");
            assertThat(hits(entry, "prezzslurlongtirm")).isEmpty();
        }

        @Test
        void stemAndAnywhereMayMatchInsideAWord() {
            for (MatchMode mode : List.of(MatchMode.STEM, MatchMode.ANYWHERE)) {
                assertThat(hits(entry(TERM, mode, 1), "prezzslurlongtirmville"))
                        .as("%s", mode)
                        .containsExactly("3-17:1");
            }
        }

        @Test
        void inTheFlatCandidateOnlyAnywhereMayMatchInsideIt() {
            // "zz slurlong tirm" runs together into one word in the flat candidate.
            for (MatchMode mode : MatchMode.values()) {
                assertThat(hits(entry(TERM, mode, 1), flat("zz slurlong tirm")))
                        .as("%s", mode)
                        .containsExactly("0-14:1");
            }
            for (MatchMode mode : List.of(MatchMode.WHOLE_WORD, MatchMode.PREFIX, MatchMode.STEM)) {
                assertThat(hits(entry(TERM, mode, 1), flat("pre zzslurlong tirm")))
                        .as("%s", mode)
                        .isEmpty();
            }
            assertThat(hits(entry(TERM, MatchMode.ANYWHERE, 1), flat("pre zzslurlong tirm")))
                    .containsExactly("3-17:1");
        }
    }

    /**
     * Many spellings in one index, sharing prefixes, in every mode and at both tolerances, over an
     * alphabet with non-ASCII and supplementary letters: the index finds exactly what one index per
     * entry finds, in every candidate. This guards what only a shared trie has, the bounds merged over
     * a subtree and terminals of different kinds on one node.
     */
    @Test
    void aSharedIndexFindsWhatOneIndexPerEntryFinds() {
        String[] letters = {"a", "b", "z", "\u014b", "\u0253", "\u0283", "\u1e71", "\u00e1", "\ud801\udc28"};
        String[] prefixes = {"zab", "za\u014b", "\u0253az", "zzz"};
        MatchMode[] modes = MatchMode.values();
        Random random = new Random(2022);
        int found = 0;
        for (int round = 0; round < 150; round++) {
            List<LexiconEntry> entries = new ArrayList<>();
            int count = 5 + random.nextInt(25);
            for (int e = 0; e < count; e++) {
                StringBuilder term = new StringBuilder(prefixes[random.nextInt(prefixes.length)]);
                int length = 6 + random.nextInt(7);
                while (term.codePointCount(0, term.length()) < length) {
                    term.append(letters[random.nextInt(letters.length)]);
                }
                int tolerance = length >= 10 && random.nextBoolean() ? 2 : 1;
                entries.add(new LexiconEntry(
                        "LEX-zz-" + e,
                        term.toString(),
                        List.of(),
                        List.of("en"),
                        Category.HATE_SPEECH,
                        Optional.of(TargetGroup.RACE),
                        Severity.SEVERE,
                        modes[random.nextInt(modes.length)],
                        tolerance,
                        List.of(),
                        EntryStatus.ACTIVE,
                        "synthetic fixture",
                        ""));
            }
            StringBuilder input = new StringBuilder();
            for (int w = 0; w < 3; w++) {
                String source = entries.get(random.nextInt(count)).term();
                StringBuilder word = new StringBuilder(source);
                int at = random.nextInt(word.length());
                if (!Character.isSurrogate(word.charAt(at))) {
                    word.setCharAt(at, 'b');
                }
                input.append(random.nextBoolean() ? "x" : "").append(word).append(' ');
            }
            List<NormalisedText> candidates =
                    NORMALISER.normalise(input.toString().strip());

            List<String> shared = new ArrayList<>();
            FuzzyIndex.build(entries, NORMALISER)
                    .search(
                            candidates,
                            (candidate, entry, start, end, distance, ws, we) -> shared.add(candidates.indexOf(candidate)
                                    + "#" + entry + "@" + start + "-" + end + ":" + distance));
            List<String> separate = new ArrayList<>();
            for (int e = 0; e < count; e++) {
                int id = e;
                FuzzyIndex.build(List.of(entries.get(e)), NORMALISER)
                        .search(
                                candidates,
                                (candidate, entry, start, end, distance, ws, we) ->
                                        separate.add(candidates.indexOf(candidate) + "#" + id + "@" + start + "-" + end
                                                + ":" + distance));
            }
            assertThat(shared).as("round %d", round).containsExactlyInAnyOrderElementsOf(separate);
            found += shared.size();
        }
        assertThat(found)
                .as("hits over all rounds, so the comparison is not of empty lists")
                .isGreaterThan(150);
    }

    /**
     * The trie walk gives the same distance as a plain optimal-string-alignment computation, for
     * random words near random terms over a small alphabet, where edits collide most.
     */
    @Nested
    class AgreesWithAPlainDistance {

        private static final String ALPHABET = "abcz";

        @Test
        void wholeWords() {
            Random random = new Random(22);
            for (int round = 0; round < 3_000; round++) {
                String term = randomWord(random, 10 + random.nextInt(4));
                String word = mutate(random, term, random.nextInt(4));
                int expected = osa(term, word);
                List<String> found = hits(entry(term, MatchMode.WHOLE_WORD, 2), word);
                if (expected >= 1 && expected <= 2) {
                    assertThat(found)
                            .as("%s against %s", word, term)
                            .containsExactly("0-" + word.length() + ":" + expected);
                } else {
                    assertThat(found).as("%s against %s", word, term).isEmpty();
                }
            }
        }

        @Test
        void insideWords() {
            Random random = new Random(47);
            for (int round = 0; round < 3_000; round++) {
                String term = randomWord(random, 10 + random.nextInt(4));
                String word = randomWord(random, random.nextInt(4))
                        + mutate(random, term, random.nextInt(4))
                        + randomWord(random, random.nextInt(4));
                int expected = bestSubstring(term, word);
                List<String> found = hits(entry(term, MatchMode.STEM, 2), word);
                int least = Integer.MAX_VALUE;
                int previousEnd = 0;
                for (String hit : found) {
                    int dash = hit.indexOf('-');
                    int colon = hit.indexOf(':');
                    int start = Integer.parseInt(hit.substring(0, dash));
                    int end = Integer.parseInt(hit.substring(dash + 1, colon));
                    int distance = Integer.parseInt(hit.substring(colon + 1));
                    assertThat(distance).isBetween(1, 2);
                    assertThat(start).as("hits of one word do not overlap").isGreaterThanOrEqualTo(previousEnd);
                    assertThat(osa(term, word.substring(start, end)))
                            .as("span %s of %s against %s", hit, word, term)
                            .isEqualTo(distance);
                    least = Math.min(least, distance);
                    previousEnd = end;
                }
                if (expected == 1 || expected == 2) {
                    assertThat(least).as("%s against %s", word, term).isEqualTo(expected);
                } else if (expected > 2) {
                    assertThat(found).as("%s against %s", word, term).isEmpty();
                }
            }
        }

        private static String randomWord(Random random, int length) {
            StringBuilder word = new StringBuilder();
            for (int i = 0; i < length; i++) {
                word.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
            }
            return word.toString();
        }

        private static String mutate(Random random, String term, int edits) {
            StringBuilder word = new StringBuilder(term);
            for (int i = 0; i < edits; i++) {
                int at = random.nextInt(word.length());
                char letter = ALPHABET.charAt(random.nextInt(ALPHABET.length()));
                switch (random.nextInt(4)) {
                    case 0 -> word.setCharAt(at, letter);
                    case 1 -> word.insert(at, letter);
                    case 2 -> {
                        if (word.length() > 1) {
                            word.deleteCharAt(at);
                        }
                    }
                    default -> {
                        if (at + 1 < word.length()) {
                            char first = word.charAt(at);
                            word.setCharAt(at, word.charAt(at + 1));
                            word.setCharAt(at + 1, first);
                        }
                    }
                }
            }
            return word.toString();
        }

        /**
         * Words of 60 to 150 code points span one, two and three {@code long}s of the bit rows, so
         * every row path is checked against a plain table: stem hits against the best free-start
         * alignment, prefix hits against the best alignment from the start of the word.
         */
        @Test
        void longWords() {
            Random random = new Random(64);
            for (int round = 0; round < 600; round++) {
                String term = randomWord(random, 10 + random.nextInt(4));
                int width = 60 + random.nextInt(91);
                String planted = mutate(random, term, random.nextInt(4));
                int at = random.nextInt(width);
                String filler = randomWord(random, width);
                String word = (filler.substring(0, at) + planted + filler.substring(at)).substring(0, width);
                String where = word + " against " + term;

                int floating = plainTable(term, word, true);
                List<String> stem = hits(entry(term, MatchMode.STEM, 2), word);
                assertLeast(stem, floating, term, word, where);

                int anchored = plainTable(term, word, false);
                List<String> prefix = hits(entry(term, MatchMode.PREFIX, 2), word);
                assertLeast(prefix, anchored, term, word, where);
            }
        }

        private static void assertLeast(List<String> found, int expected, String term, String word, String where) {
            int least = Integer.MAX_VALUE;
            for (String hit : found) {
                int dash = hit.indexOf('-');
                int colon = hit.indexOf(':');
                int start = Integer.parseInt(hit.substring(0, dash));
                int end = Integer.parseInt(hit.substring(dash + 1, colon));
                int distance = Integer.parseInt(hit.substring(colon + 1));
                assertThat(osa(term, word.substring(start, end))).as(where).isEqualTo(distance);
                least = Math.min(least, distance);
            }
            if (expected == 1 || expected == 2) {
                assertThat(least).as(where).isEqualTo(expected);
            } else if (expected > 2) {
                assertThat(found).as(where).isEmpty();
            }
        }

        /** The smallest distance of {@code term} to a part of {@code word} ending anywhere, starting anywhere or at 0. */
        private static int plainTable(String term, String word, boolean freeStart) {
            int[][] d = new int[term.length() + 1][word.length() + 1];
            for (int j = 0; j <= word.length(); j++) {
                d[0][j] = freeStart ? 0 : j;
            }
            for (int i = 1; i <= term.length(); i++) {
                d[i][0] = i;
                for (int j = 1; j <= word.length(); j++) {
                    int cost = term.charAt(i - 1) == word.charAt(j - 1) ? 0 : 1;
                    d[i][j] = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost);
                    if (i > 1
                            && j > 1
                            && term.charAt(i - 1) == word.charAt(j - 2)
                            && term.charAt(i - 2) == word.charAt(j - 1)) {
                        d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
                    }
                }
            }
            int best = Integer.MAX_VALUE;
            for (int j = 1; j <= word.length(); j++) {
                best = Math.min(best, d[term.length()][j]);
            }
            return best;
        }

        private static int bestSubstring(String term, String word) {
            int best = Integer.MAX_VALUE;
            for (int start = 0; start <= word.length(); start++) {
                for (int end = start; end <= word.length(); end++) {
                    best = Math.min(best, osa(term, word.substring(start, end)));
                }
            }
            return best;
        }

        /** Optimal string alignment distance: substitution, insertion, deletion, adjacent transposition. */
        private static int osa(String a, String b) {
            int[][] d = new int[a.length() + 1][b.length() + 1];
            for (int i = 0; i <= a.length(); i++) {
                d[i][0] = i;
            }
            for (int j = 0; j <= b.length(); j++) {
                d[0][j] = j;
            }
            for (int i = 1; i <= a.length(); i++) {
                for (int j = 1; j <= b.length(); j++) {
                    int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                    d[i][j] = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost);
                    if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) {
                        d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
                    }
                }
            }
            return d[a.length()][b.length()];
        }
    }
}
