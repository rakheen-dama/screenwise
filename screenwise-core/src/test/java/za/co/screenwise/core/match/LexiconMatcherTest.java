package za.co.screenwise.core.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.MatchMode;
import za.co.screenwise.core.data.VocabularyKind;
import za.co.screenwise.core.engine.EvidenceRef;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.SignalSource;
import za.co.screenwise.core.normalise.DefaultNormaliser;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;
import za.co.screenwise.core.testsupport.SyntheticTokens;
import za.co.screenwise.core.vocab.VocabularyIndex;

class LexiconMatcherTest {

    private static final Normaliser NORMALISER = new DefaultNormaliser();

    private static final String ROOT = "zzroot";
    private static final String PREFIX = "zzpre";

    private static final VocabularyIndex NO_VOCABULARY = VocabularyIndex.build(List.of(), NORMALISER);

    private static List<LexiconMatch> match(List<LexiconEntry> entries, String input) {
        return match(entries, NO_VOCABULARY, input);
    }

    private static List<LexiconMatch> match(List<LexiconEntry> entries, VocabularyIndex vocabulary, String input) {
        return LexiconMatcher.build(entries, NORMALISER, vocabulary).match(NORMALISER.normalise(input));
    }

    private static VocabularyIndex vocabulary(String... tokens) {
        return VocabularyIndex.build(
                List.of(new BenignVocabulary(VocabularyKind.WORD, List.of("en"), "synthetic", "n/a", List.of(tokens))),
                NORMALISER);
    }

    private static List<LexiconMatch> match(LexiconEntry entry, String input) {
        return match(List.of(entry), input);
    }

    /** Each match as {@code id@start-end}. */
    private static List<String> found(List<LexiconMatch> matches) {
        return matches.stream()
                .map(match -> match.entry().id() + "@" + match.start() + "-" + match.end())
                .toList();
    }

    private static LexiconEntry entry(String id, String term, MatchMode mode) {
        return entry(id, term, mode, List.of(), List.of());
    }

    private static LexiconEntry entry(
            String id, String term, MatchMode mode, List<String> variants, List<String> allowPhrases) {
        return new LexiconEntry(
                id,
                term,
                variants,
                List.of("zu"),
                Category.INSULT,
                Optional.empty(),
                Severity.MEDIUM,
                mode,
                0,
                allowPhrases,
                EntryStatus.ACTIVE,
                "synthetic fixture",
                "");
    }

    private static LexiconEntry badwordWithAllowPhrase() {
        LexiconEntry e = SyntheticTokens.badword();
        return new LexiconEntry(
                e.id(),
                e.term(),
                e.variants(),
                e.languages(),
                e.category(),
                e.targetGroup(),
                e.severity(),
                e.matchMode(),
                e.fuzzyTolerance(),
                List.of("zzbadword lime"),
                e.status(),
                e.provenance(),
                e.notes());
    }

    @Test
    void matchesATermWithItsSpanInTheOriginalText() {
        assertThat(found(match(SyntheticTokens.badword(), "The ZZBADWORD club")))
                .containsExactly("LEX-zz-0001@4-13");
    }

    @Test
    void reportsSpansInOriginalCodePointsWhenNormalisationChangesLength() {
        // The ligature before the term expands to two code points; the span still points at the original.
        assertThat(found(match(SyntheticTokens.badword(), "ﬁ zzbadword"))).containsExactly("LEX-zz-0001@2-11");
    }

    @Test
    void matchesVariantsAndNormalisesTermsLikeInput() {
        LexiconEntry entry = entry("LEX-zz-0009", "zzbadword", MatchMode.WHOLE_WORD, List.of("ZZBADWERD"), List.of());

        assertThat(found(match(entry, "zzbadwerd"))).containsExactly("LEX-zz-0009@0-9");
    }

    @Test
    void ignoresEntriesThatAreNotActive() {
        LexiconEntry e = SyntheticTokens.badword();
        LexiconEntry retired = new LexiconEntry(
                e.id(),
                e.term(),
                e.variants(),
                e.languages(),
                e.category(),
                e.targetGroup(),
                e.severity(),
                e.matchMode(),
                e.fuzzyTolerance(),
                e.allowPhrases(),
                EntryStatus.RETIRED,
                e.provenance(),
                e.notes());

        assertThat(match(retired, "zzbadword")).isEmpty();
    }

    @Test
    void findsEveryEntryInOneTextOrderedBySpan() {
        List<LexiconEntry> entries = List.of(SyntheticTokens.badword(), SyntheticTokens.mild());

        assertThat(found(match(entries, "zzmild zzbadword zzmild")))
                .containsExactly("LEX-zz-0003@0-6", "LEX-zz-0001@7-16", "LEX-zz-0003@17-23");
    }

    @Nested
    class MatchModes {

        @Test
        void wholeWordDoesNotMatchInsideALongerInnocentWordInAnyCandidate() {
            for (String innocent : SyntheticTokens.INNOCENT_CONTAINING_BADWORD) {
                assertThat(match(SyntheticTokens.badword(), "the " + innocent + " club"))
                        .as("innocent word of %d code points", innocent.length())
                        .isEmpty();
            }
        }

        @Test
        void prefixMatchesOnlyAtTheStartOfAWord() {
            LexiconEntry entry = entry("LEX-zz-0005", PREFIX, MatchMode.PREFIX);

            assertThat(found(match(entry, "the zzprefixed club"))).containsExactly("LEX-zz-0005@4-9");
            assertThat(found(match(entry, "club zzpre"))).containsExactly("LEX-zz-0005@5-10");
            assertThat(match(entry, "the unzzprefixed club")).isEmpty();
            assertThat(match(entry, "the unzzpre club")).isEmpty();
        }

        @Test
        void stemMatchesARootInsideAnAgglutinatedWord() {
            LexiconEntry entry = entry("LEX-zz-0004", ROOT, MatchMode.STEM);

            assertThat(found(match(entry, "ukuzzrootwa club"))).containsExactly("LEX-zz-0004@3-9");
            assertThat(found(match(entry, "uku-zz-root-wa"))).containsExactly("LEX-zz-0004@4-11");
            assertThat(match(entry, "zzroo tree")).isEmpty();
        }

        @Test
        void anywhereMatchesInsideALongerWord() {
            LexiconEntry entry = entry("LEX-zz-0002", SyntheticTokens.SLUR, MatchMode.ANYWHERE);

            assertThat(found(match(entry, "the prezzslurville club"))).containsExactly("LEX-zz-0002@7-13");
            assertThat(match(entry, "the prezzsluville club")).isEmpty();
        }

        @Test
        void inTheFlatCandidateOnlyAnywhereCrossesWordBoundaries() {
            // Every multi-word name has a flat candidate; a root there may straddle two innocent words.
            LexiconEntry stem = entry("LEX-zz-0004", ROOT, MatchMode.STEM);
            LexiconEntry anywhere = entry("LEX-zz-0002", SyntheticTokens.SLUR, MatchMode.ANYWHERE);

            assertThat(match(stem, "abczz rootdef")).isEmpty();
            assertThat(found(match(anywhere, "abczz slurdef"))).containsExactly("LEX-zz-0002@3-10");
        }

        @Test
        void inTheFlatCandidateATermSpacedOutAsTheWholeInputMatchesInEveryMode() {
            for (MatchMode mode : MatchMode.values()) {
                LexiconEntry entry = entry("LEX-zz-0004", ROOT, mode);

                assertThat(found(match(entry, "zz root"))).as("%s", mode).containsExactly("LEX-zz-0004@0-7");
                assertThat(match(entry, "zz root club")).as("%s", mode).hasSize(mode == MatchMode.ANYWHERE ? 1 : 0);
            }
        }
    }

    @Nested
    class AllowPhrases {

        @ParameterizedTest
        @ValueSource(
                strings = {
                    "zzbadword lime",
                    "ZZBADWORD Lime",
                    "zzb4dword lime",
                    "zzbadword-lime",
                    "the zzbadword lime club"
                })
        void cancelTheHitsInsideThem(String input) {
            assertThat(match(badwordWithAllowPhrase(), input)).isEmpty();
        }

        @Test
        void doNotCancelASecondOccurrenceOutsideThePhrase() {
            assertThat(found(match(badwordWithAllowPhrase(), "zzbadword lime zzbadword")))
                    .containsExactly("LEX-zz-0001@15-24");
        }

        @Test
        void cancelOnlyTheirOwnEntry() {
            LexiconEntry other = entry("LEX-zz-0009", "zzbadword", MatchMode.WHOLE_WORD);

            assertThat(found(match(List.of(badwordWithAllowPhrase(), other), "zzbadword lime")))
                    .containsExactly("LEX-zz-0009@0-9");
        }

        @Test
        void bindWithTheirEntrysMatchMode() {
            // A whole-word entry's phrase is whole words too; a stem entry's phrase covers inflected forms.
            LexiconEntry stem = entry("LEX-zz-0004", ROOT, MatchMode.STEM, List.of(), List.of("zzrootmasjien"));

            assertThat(found(match(badwordWithAllowPhrase(), "zzbadword limerick")))
                    .containsExactly("LEX-zz-0001@0-9");
            assertThat(match(stem, "zzrootmasjiene")).isEmpty();
        }
    }

    @Nested
    class OneMatchPerOccurrence {

        @Test
        void aHitFoundThroughSeveralCandidatesIsOneMatch() {
            // The primary and the leet reading of "s0ciety" both contain the term at the same span.
            List<NormalisedText> candidates = NORMALISER.normalise("zzbadword s0ciety");
            assertThat(candidates).hasSizeGreaterThan(2);

            assertThat(found(LexiconMatcher.build(List.of(SyntheticTokens.badword()), NORMALISER, NO_VOCABULARY)
                            .match(candidates)))
                    .containsExactly("LEX-zz-0001@0-9");
        }

        @Test
        void overlappingHitsOfOneEntryAreOneMatchCoveringThemAll() {
            LexiconEntry entry = entry("LEX-zz-0002", "zzsl", MatchMode.ANYWHERE, List.of("zzslu"), List.of());

            assertThat(found(match(entry, "azzsluz"))).containsExactly("LEX-zz-0002@1-6");
        }

        @Test
        void twoOccurrencesAreTwoMatchesAndTwoSignals() {
            List<LexiconMatch> matches = match(SyntheticTokens.badword(), "zzbadword and zzb4dword");

            assertThat(found(matches)).containsExactly("LEX-zz-0001@0-9", "LEX-zz-0001@14-23");
            assertThat(matches.stream().map(LexiconMatch::toSignal).distinct())
                    .extracting(Signal::evidence)
                    .containsExactly(new EvidenceRef("LEX-zz-0001", 0, 9), new EvidenceRef("LEX-zz-0001", 14, 23));
        }

        @Test
        void touchingOccurrencesStayApart() {
            LexiconEntry entry = entry("LEX-zz-0002", "zzsl", MatchMode.ANYWHERE);

            assertThat(found(match(entry, "zzslzzsl"))).containsExactly("LEX-zz-0002@0-4", "LEX-zz-0002@4-8");
        }
    }

    @Nested
    class Scores {

        @Test
        void aHitInThePrimaryCandidateScoresOne() {
            assertThat(match(SyntheticTokens.badword(), "zzbadword s0ciety"))
                    .singleElement()
                    .extracting(LexiconMatch::score)
                    .isEqualTo(1.0);
        }

        @ParameterizedTest
        @ValueSource(strings = {"zzb4dword", "zz-bad-word", "zzbaaadword", "zzbádword"})
        void aHitFoundOnlyInDerivedCandidatesScoresLower(String input) {
            assertThat(match(SyntheticTokens.badword(), input))
                    .singleElement()
                    .extracting(LexiconMatch::score)
                    .isEqualTo(LexiconMatcher.DERIVED_SCORE);
            assertThat(LexiconMatcher.DERIVED_SCORE).isLessThan(1.0).isGreaterThan(0.8);
        }
    }

    @Nested
    class ReadingsOfASpelling {

        private static final double DERIVED = LexiconMatcher.DERIVED_SCORE;

        /** The one match's span and score, as {@code start-end score}. */
        private static String single(LexiconEntry entry, String input) {
            List<LexiconMatch> matches = match(entry, input);
            assertThat(matches).as("%s", input).hasSize(1);
            LexiconMatch only = matches.getFirst();
            return only.start() + "-" + only.end() + " " + only.score();
        }

        @ParameterizedTest
        @CsvSource({
            "zzrôot, 0-6 1.0",
            "ZZRÔOT, 0-6 1.0",
            // Decomposed: the mark is its own code point, composed again by NFKC; the span counts it.
            "zzro\u0302ot, 0-7 1.0",
            "zzroot, 0-6 0.9",
            "ZZROOT, 0-6 0.9",
            "zzröot, 0-6 0.9",
            "the zzroot club, 4-10 0.9"
        })
        void aTermCuratedWithAMarkMatchesTheWordWithoutIt(String input, String expected) {
            LexiconEntry marked = entry("LEX-zz-0004", "zzrôot", MatchMode.WHOLE_WORD);

            assertThat(single(marked, input)).isEqualTo(expected);
        }

        @Test
        void theExpectedScoresAboveAreTheMatchersConstants() {
            // The CSV rows above spell the scores out; this keeps them tied to the constants.
            assertThat(DERIVED).isEqualTo(0.9);
        }

        @ParameterizedTest
        @CsvSource({"zzroot, 0-6 1.0", "zzrôot, 0-6 0.9", "ZZRÔOT, 0-6 0.9"})
        void aMarkFreeTermStillMatchesMarkedInput(String input, String expected) {
            assertThat(single(entry("LEX-zz-0004", ROOT, MatchMode.WHOLE_WORD), input))
                    .isEqualTo(expected);
        }

        @ParameterizedTest
        @EnumSource(
                value = MatchMode.class,
                names = {"WHOLE_WORD", "ANYWHERE"})
        void aMultiWordTermMatchesItsWordsRunTogether(MatchMode mode) {
            LexiconEntry spaced = entry("LEX-zz-0005", "zzbad word", mode);

            assertThat(single(spaced, "zzbadword")).isEqualTo("0-9 " + DERIVED);
            assertThat(single(spaced, "the ZZBADWORD club")).isEqualTo("4-13 " + DERIVED);
            assertThat(single(spaced, "zzbad word")).isEqualTo("0-10 1.0");
            assertThat(single(spaced, "the zzbad word club")).isEqualTo("4-14 1.0");
        }

        @Test
        void aRunTogetherTermStillBindsWithItsMode() {
            LexiconEntry wholeWord = entry("LEX-zz-0005", "zzbad word", MatchMode.WHOLE_WORD);
            LexiconEntry prefix = entry("LEX-zz-0005", "zzbad word", MatchMode.PREFIX);
            LexiconEntry stem = entry("LEX-zz-0005", "zzbad word", MatchMode.STEM);
            LexiconEntry anywhere = entry("LEX-zz-0005", "zzbad word", MatchMode.ANYWHERE);

            assertThat(match(wholeWord, "azzbadwordy")).isEmpty();
            assertThat(single(prefix, "zzbadwordy")).isEqualTo("0-9 " + DERIVED);
            assertThat(match(prefix, "xzzbadword")).isEmpty();
            assertThat(single(stem, "azzbadwordy")).isEqualTo("1-10 " + DERIVED);
            assertThat(single(anywhere, "azzbadwordy")).isEqualTo("1-10 " + DERIVED);
        }

        @Test
        void aRunTogetherTermSpacedOutAsTheWholeInputMatchesInTheFlatCandidate() {
            LexiconEntry wholeWord = entry("LEX-zz-0005", "zzbad word", MatchMode.WHOLE_WORD);

            assertThat(single(wholeWord, "zzb adword")).isEqualTo("0-10 " + DERIVED);
            assertThat(match(wholeWord, "zzb adword club")).isEmpty();
        }

        @Test
        void aTermHoldingAnEmojiDoesNotMatchItsWordsAlone() {
            LexiconEntry withEmoji = entry("LEX-zz-0005", "zzbad \uD83D\uDCA9", MatchMode.WHOLE_WORD);

            assertThat(match(withEmoji, "zzbad")).isEmpty();
            assertThat(single(withEmoji, "zzbad \uD83D\uDCA9")).isEqualTo("0-7 1.0");
        }

        @Test
        void aTermWithAMarkAndASpaceMatchesBothDropped() {
            LexiconEntry both = entry("LEX-zz-0005", "zzbád word", MatchMode.WHOLE_WORD);

            assertThat(single(both, "zzbadword")).isEqualTo("0-9 " + DERIVED);
            assertThat(single(both, "zzbád word")).isEqualTo("0-10 1.0");
        }

        @ParameterizedTest
        @ValueSource(strings = {"zzroot lime", "ZZROOT LIME", "zzrôot lime", "zzrootlime", "the zzroot lime club"})
        void anAllowPhraseCuratedWithAMarkCancelsItsHitWhenTheInputOmitsIt(String input) {
            LexiconEntry entry = entry("LEX-zz-0004", "zzrôot", MatchMode.ANYWHERE, List.of(), List.of("zzrôot lime"));

            assertThat(match(entry, input)).isEmpty();
            assertThat(match(entry, input.replaceAll("(?i)lime", "club"))).hasSize(1);
        }

        @Test
        void aStemAllowPhraseCuratedWithAMarkCancelsItsHitWhenTheInputOmitsIt() {
            LexiconEntry stem = entry("LEX-zz-0004", "zzrôot", MatchMode.STEM, List.of(), List.of("zzrôotmasjien"));

            assertThat(match(stem, "zzrootmasjiene")).isEmpty();
            assertThat(match(stem, "zzrootkop")).hasSize(1);
        }

        @Test
        void aVariantCuratedWithoutTheMarkIsAnExactSpelling() {
            LexiconEntry entry = entry("LEX-zz-0004", "zzrôot", MatchMode.WHOLE_WORD, List.of(ROOT), List.of());

            assertThat(single(entry, "zzroot")).isEqualTo("0-6 1.0");
            assertThat(single(entry, "zzrôot")).isEqualTo("0-6 1.0");
        }

        @Test
        void oneOccurrenceHitBySeveralReadingsIsOneSignal() {
            LexiconEntry entry =
                    entry("LEX-zz-0005", "zzbád word", MatchMode.ANYWHERE, List.of("zzbad word"), List.of());

            List<LexiconMatch> matches = match(entry, "zzbád word and zzbadword");

            assertThat(found(matches)).containsExactly("LEX-zz-0005@0-10", "LEX-zz-0005@15-24");
            assertThat(matches).extracting(LexiconMatch::score).containsExactly(1.0, DERIVED);
            assertThat(matches.stream().map(LexiconMatch::toSignal))
                    .extracting(Signal::evidence)
                    .containsExactly(new EvidenceRef("LEX-zz-0005", 0, 10), new EvidenceRef("LEX-zz-0005", 15, 24));
        }
    }

    @Nested
    class Fuzzy {

        private static final String TERM = "zzslurlongterm";

        private static LexiconEntry severe(int tolerance, MatchMode mode, List<String> variants, List<String> phrases) {
            return new LexiconEntry(
                    "LEX-zz-0002",
                    TERM,
                    variants,
                    List.of("en"),
                    Category.HATE_SPEECH,
                    Optional.of(TargetGroup.RACE),
                    Severity.SEVERE,
                    mode,
                    tolerance,
                    phrases,
                    EntryStatus.ACTIVE,
                    "synthetic fixture",
                    "");
        }

        private static LexiconEntry severe(int tolerance) {
            return severe(tolerance, MatchMode.WHOLE_WORD, List.of(), List.of());
        }

        @Test
        void aNearMissIsAFuzzySignalWithItsDistanceInTheEvidence() {
            LexiconMatch match =
                    match(List.of(severe(1)), "the zzslurlongtirm club").getFirst();

            assertThat(match.distance()).isEqualTo(1);
            assertThat(match.toSignal())
                    .isEqualTo(new Signal(
                            SignalSource.LEXICON_FUZZY,
                            Category.HATE_SPEECH,
                            Optional.of(TargetGroup.RACE),
                            Severity.SEVERE,
                            LexiconMatcher.FUZZY_SCORE,
                            new EvidenceRef("LEX-zz-0002", 4, 18, 1)));
        }

        @Test
        void fuzzyScoresBelowADerivedExactHit() {
            assertThat(LexiconMatcher.FUZZY_SCORE).isLessThan(LexiconMatcher.DERIVED_SCORE);
            // In a derived candidate too: the leet reading of "zzs1urlongtirm" is one edit away.
            assertThat(match(List.of(severe(1)), "zzs1urlongtirm"))
                    .singleElement()
                    .extracting(LexiconMatch::score, LexiconMatch::distance)
                    .containsExactly(LexiconMatcher.FUZZY_SCORE, 1);
        }

        @Test
        void twoEditsNeedAnEntryThatAllowsThem() {
            assertThat(match(List.of(severe(1)), "zzslurlongtirn")).isEmpty();
            assertThat(match(List.of(severe(2)), "zzslurlongtirn"))
                    .singleElement()
                    .extracting(LexiconMatch::distance)
                    .isEqualTo(2);
        }

        @Test
        void anEntryWithoutToleranceIsNeverFuzzy() {
            assertThat(match(SyntheticTokens.badword(), "zzbadwxrd")).isEmpty();
        }

        @Test
        void anExactAndAFuzzyHitOfOneOccurrenceAreOneExactMatch() {
            // The variant matches exactly; the term is one edit from it.
            LexiconEntry entry = severe(1, MatchMode.WHOLE_WORD, List.of("zzslurlongterms"), List.of());

            assertThat(match(List.of(entry), "zzslurlongterms")).singleElement().satisfies(match -> {
                assertThat(match.distance()).isZero();
                assertThat(match.score()).isEqualTo(1.0);
                assertThat(match.toSignal().source()).isEqualTo(SignalSource.LEXICON);
                assertThat(match.toSignal().evidence().distance()).isEmpty();
            });
        }

        @Test
        void anAllowPhraseSuppressesTheFuzzyHitInsideIt() {
            LexiconEntry entry = severe(1, MatchMode.WHOLE_WORD, List.of(), List.of("zzslurlongterms museum"));

            assertThat(match(List.of(entry), "zzslurlongterms museum")).isEmpty();
            assertThat(found(match(List.of(entry), "zzslurlongterms"))).containsExactly("LEX-zz-0002@0-15");
            assertThat(found(match(List.of(entry), "zzslurlongterms museum zzslurlongtirm")))
                    .containsExactly("LEX-zz-0002@23-37");
        }

        @Test
        void aBenignWordSuppressesTheFuzzyHitOnIt() {
            VocabularyIndex vocabulary = vocabulary("zzslurlongtirm", "club");

            assertThat(match(List.of(severe(1)), vocabulary, "zzslurlongtirm club"))
                    .isEmpty();
            assertThat(found(match(List.of(severe(1)), vocabulary, "zzslurlongtarm club")))
                    .containsExactly("LEX-zz-0002@0-14");
        }

        @Test
        void aBenignWordNeverSuppressesAnExactHit() {
            assertThat(found(match(List.of(severe(1)), vocabulary(TERM), TERM))).containsExactly("LEX-zz-0002@0-14");
        }

        @Test
        void aBenignWordOfThePrimaryCandidateSuppressesFuzzyHitsInItsDerivedReadings() {
            // Stripping the mark reads "zzslurlongtirm", one edit away; the word as written is listed.
            VocabularyIndex vocabulary = vocabulary("zzslurl\u00f3ngtirm");

            assertThat(match(List.of(severe(1)), vocabulary, "zzslurl\u00f3ngtirm"))
                    .isEmpty();
            assertThat(match(List.of(severe(1)), "zzslurl\u00f3ngtirm")).isNotEmpty();
        }

        @Test
        void aBenignAlignedSpanInsideAWordSuppressesTheHit() {
            LexiconEntry anywhere = severe(1, MatchMode.ANYWHERE, List.of(), List.of());

            assertThat(match(List.of(anywhere), vocabulary("zzslurlongtirm"), "prezzslurlongtirmville"))
                    .isEmpty();
            assertThat(found(match(List.of(anywhere), "prezzslurlongtirmville")))
                    .containsExactly("LEX-zz-0002@3-17");
        }

        @Test
        void aNearMissSpacedAcrossBenignWordsStillMatches() {
            // The flat candidate exists to catch a term spaced out as the whole input.
            VocabularyIndex vocabulary = vocabulary("zzslur", "longtirm");

            assertThat(found(match(List.of(severe(1)), vocabulary, "zzslur longtirm")))
                    .containsExactly("LEX-zz-0002@0-15");
        }
    }

    @Nested
    class Universal {

        private static final LexiconEntry EVERYWHERE = SyntheticTokens.everywhere();

        private static LexiconEntry withSpellings(List<String> variants, List<String> phrases) {
            LexiconEntry e = SyntheticTokens.everywhere();
            return new LexiconEntry(
                    e.id(),
                    e.term(),
                    variants,
                    e.languages(),
                    e.category(),
                    e.targetGroup(),
                    e.severity(),
                    e.matchMode(),
                    e.fuzzyTolerance(),
                    phrases,
                    e.status(),
                    e.provenance(),
                    e.notes());
        }

        @Test
        void anExactHitStandsWhenTheVocabularyListsTheTerm() {
            assertThat(match(List.of(EVERYWHERE), vocabulary(SyntheticTokens.EVERYWHERE), "zzeverywhere club"))
                    .singleElement()
                    .satisfies(match -> {
                        assertThat(match.toSignal().source()).isEqualTo(SignalSource.LEXICON);
                        assertThat(match.score()).isEqualTo(1.0);
                    });
        }

        @Test
        void aNearMissOnABenignWordIsKeptAndMarked() {
            VocabularyIndex vocabulary = vocabulary(SyntheticTokens.EVERYWHERE_NEAR_MISS, "club");

            assertThat(match(List.of(EVERYWHERE), vocabulary, "zzeverywhery club"))
                    .singleElement()
                    .satisfies(match -> {
                        assertThat(match.nearBenign()).isTrue();
                        assertThat(match.toSignal())
                                .isEqualTo(new Signal(
                                        SignalSource.LEXICON_FUZZY_BENIGN,
                                        Category.PROFANITY,
                                        Severity.SEVERE,
                                        LexiconMatcher.FUZZY_SCORE,
                                        new EvidenceRef("LEX-all-0001", 0, 12, 1)));
                    });
        }

        @Test
        void aNearMissInsideABenignWordAsWrittenIsKeptAndMarked() {
            // Stripping the mark reads "zzeverywhery", one edit away; the vocabulary lists the word as written.
            VocabularyIndex vocabulary = vocabulary("zzeverywh\u00e9ry");

            assertThat(match(List.of(EVERYWHERE), vocabulary, "zzeverywh\u00e9ry"))
                    .singleElement()
                    .extracting(LexiconMatch::nearBenign)
                    .isEqualTo(true);
        }

        @Test
        void aNearMissOnAnUnlistedWordIsAnOrdinaryFuzzyHit() {
            assertThat(match(List.of(EVERYWHERE), vocabulary("club"), "zzeverywhera club"))
                    .singleElement()
                    .satisfies(match -> {
                        assertThat(match.nearBenign()).isFalse();
                        assertThat(match.toSignal().source()).isEqualTo(SignalSource.LEXICON_FUZZY);
                    });
        }

        @Test
        void anUnguardedFuzzyHitOutweighsAGuardedOneInTheSameOccurrence() {
            // The word as written is one edit away and unlisted; its leet reading is one edit away and listed.
            assertThat(match(List.of(EVERYWHERE), vocabulary("zzeverywhera"), "zzeverywher4"))
                    .singleElement()
                    .satisfies(match -> {
                        assertThat(match.distance()).isEqualTo(1);
                        assertThat(match.nearBenign()).isFalse();
                    });
        }

        @Test
        void anExactHitOutweighsAGuardedFuzzyOneInTheSameOccurrence() {
            // The variant is exact and listed; the term is one edit from it.
            LexiconEntry entry = withSpellings(List.of("zzeverywheres"), List.of());

            assertThat(match(List.of(entry), vocabulary("zzeverywheres"), "zzeverywheres"))
                    .singleElement()
                    .satisfies(match -> {
                        assertThat(match.distance()).isZero();
                        assertThat(match.nearBenign()).isFalse();
                        assertThat(match.toSignal().source()).isEqualTo(SignalSource.LEXICON);
                    });
        }

        @Test
        void allowPhrasesNeverCancelIt() {
            // The loader refuses them; an entry from the database may still carry some.
            LexiconEntry entry = withSpellings(List.of(), List.of("zzeverywhere lime", "zzeverywhera lime"));

            assertThat(found(match(List.of(entry), "zzeverywhere lime"))).containsExactly("LEX-all-0001@0-12");
            assertThat(found(match(List.of(entry), "zzeverywhera lime"))).containsExactly("LEX-all-0001@0-12");
        }

        @Test
        void entriesOfALanguageFileStillDropANearMissOnABenignWord() {
            LexiconEntry english = new LexiconEntry(
                    "LEX-zz-0009",
                    SyntheticTokens.EVERYWHERE,
                    List.of(),
                    List.of("en"),
                    Category.PROFANITY,
                    Optional.empty(),
                    Severity.SEVERE,
                    MatchMode.WHOLE_WORD,
                    1,
                    List.of(),
                    EntryStatus.ACTIVE,
                    "synthetic fixture",
                    "");

            assertThat(match(List.of(english), vocabulary(SyntheticTokens.EVERYWHERE_NEAR_MISS), "zzeverywhery"))
                    .isEmpty();
        }
    }

    @Test
    void aMatchBecomesALexiconSignalWithItsSpanButNotItsText() {
        LexiconMatch match = match(SyntheticTokens.slur(), "the zzs1ur club").getFirst();

        assertThat(match.toSignal())
                .isEqualTo(new Signal(
                        SignalSource.LEXICON,
                        Category.HATE_SPEECH,
                        Optional.of(TargetGroup.RACE),
                        Severity.SEVERE,
                        LexiconMatcher.DERIVED_SCORE,
                        new EvidenceRef("LEX-zz-0002", 4, 10)));
        assertThat(match.toString()).doesNotContain(SyntheticTokens.SLUR);
    }

    @Test
    void refusesCandidatesThatDoNotStartWithThePrimary() {
        LexiconMatcher matcher = LexiconMatcher.build(List.of(SyntheticTokens.badword()), NORMALISER, NO_VOCABULARY);
        List<NormalisedText> candidates = NORMALISER.normalise("zzb4dword");

        assertThatIllegalArgumentException().isThrownBy(() -> matcher.match(List.of()));
        assertThatIllegalArgumentException().isThrownBy(() -> matcher.match(List.of(candidates.getLast())));
    }

    /** A row that skipped the loader can hold a spelling that normalises to nothing (zero-width alone). */
    @Test
    void anEmptySpellingIsRefusedByEntryAndFieldWithoutItsValue() {
        String empty = "\u200B";
        LexiconEntry retired = new LexiconEntry(
                "LEX-zz-0098",
                empty,
                List.of(),
                List.of("zu"),
                Category.INSULT,
                Optional.empty(),
                Severity.MEDIUM,
                MatchMode.STEM,
                0,
                List.of(),
                EntryStatus.RETIRED,
                "synthetic fixture",
                "");

        assertThatIllegalArgumentException()
                .isThrownBy(() -> LexiconMatcher.build(
                        List.of(entry("LEX-zz-0099", empty, MatchMode.STEM)), NORMALISER, NO_VOCABULARY))
                .withMessage("term of entry LEX-zz-0099 normalises to nothing");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> LexiconMatcher.build(
                        List.of(entry("LEX-zz-0099", ROOT, MatchMode.STEM, List.of(), List.of("zzroot x", empty))),
                        NORMALISER,
                        NO_VOCABULARY))
                .withMessage("allow-phrase 2 of entry LEX-zz-0099 normalises to nothing");
        // Only ACTIVE entries are indexed, so only they are checked.
        assertThat(LexiconMatcher.build(List.of(retired), NORMALISER, NO_VOCABULARY))
                .isNotNull();
    }
}
