package za.co.screenwise.core.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.RestrictedListType;
import za.co.screenwise.core.data.RestrictedMatchRule;
import za.co.screenwise.core.data.RestrictedName;
import za.co.screenwise.core.engine.EvidenceRef;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.SignalSource;
import za.co.screenwise.core.normalise.DefaultNormaliser;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.testsupport.SyntheticTokens;

class RestrictedNameMatcherTest {

    private static final Normaliser NORMALISER = new DefaultNormaliser();

    private static final RestrictedName BRAND = new RestrictedName(
            "RN-B",
            SyntheticTokens.BRAND,
            List.of(),
            RestrictedListType.CLIENT_BRAND,
            RestrictedMatchRule.CONTAINS_WORD,
            List.of(),
            List.of("zzbrand fan club"),
            "synthetic fixture",
            "engineering",
            LocalDate.of(2027, 1, 1),
            EntryStatus.ACTIVE);

    private static RestrictedName entry(
            String id, String name, List<String> aliases, RestrictedMatchRule rule, List<String> qualifiers) {
        return new RestrictedName(
                id,
                name,
                aliases,
                RestrictedListType.IMPERSONATION,
                rule,
                qualifiers,
                List.of(),
                "synthetic fixture",
                "engineering",
                LocalDate.of(2027, 1, 1),
                EntryStatus.ACTIVE);
    }

    private static List<RestrictedNameMatch> matches(List<RestrictedName> entries, String input) {
        return RestrictedNameMatcher.build(entries, NORMALISER).match(NORMALISER.normalise(input));
    }

    private static List<String> ids(List<RestrictedName> entries, String input) {
        return matches(entries, input).stream().map(match -> match.entry().id()).toList();
    }

    @Test
    void exactMatchesOnlyWhenTheNameIsAllTheWordsThereAre() {
        List<RestrictedName> entries =
                List.of(entry("RN-1", "zz agency", List.of(), RestrictedMatchRule.EXACT, List.of()));

        assertThat(ids(entries, "ZZ Agency")).containsExactly("RN-1");
        assertThat(ids(entries, "  zz agency! ")).containsExactly("RN-1");
        assertThat(ids(entries, "zz agency club")).isEmpty();
    }

    @Test
    void exactJudgesNothingElseInTheSameReadingAsTheName() {
        List<RestrictedName> entries =
                List.of(entry("RN-1", "zzagency", List.of(), RestrictedMatchRule.EXACT, List.of()));

        assertThat(ids(entries, "zzag3ncy")).containsExactly("RN-1");
        assertThat(ids(entries, "z z a g e n c y")).containsExactly("RN-1");
        assertThat(ids(entries, "zzag3ncy club")).isEmpty();
        assertThat(ids(entries, "zzagency 2024")).isEmpty();
    }

    @Test
    void containsWordMatchesAWholeWordPhraseAnywhere() {
        List<RestrictedName> entries =
                List.of(entry("RN-2", "zz home office", List.of("zzho"), RestrictedMatchRule.CONTAINS_WORD, List.of()));

        assertThat(ids(entries, "the zz home office runners")).containsExactly("RN-2");
        assertThat(ids(entries, "zzho club")).containsExactly("RN-2");
        assertThat(ids(entries, "zzhome office")).isEmpty();
        assertThat(ids(entries, "zzhoho club")).isEmpty();
    }

    @Test
    void containsWithQualifierNeedsOneOfTheQualifiersAsAWordToo() {
        List<RestrictedName> entries = List.of(entry(
                "RN-3",
                "zzagency",
                List.of(),
                RestrictedMatchRule.CONTAINS_WITH_QUALIFIER,
                List.of("official", "grants")));

        assertThat(ids(entries, "zzagency official grants")).containsExactly("RN-3");
        assertThat(ids(entries, "Grants from zzagency")).containsExactly("RN-3");
        assertThat(ids(entries, "zzagency fans")).isEmpty();
        assertThat(ids(entries, "zzagency unofficial")).isEmpty();
        assertThat(ids(entries, "official club")).isEmpty();
    }

    @Test
    void ignoresEntriesThatAreNotActive() {
        RestrictedName active = entry("RN-4", "zzbrand", List.of(), RestrictedMatchRule.CONTAINS_WORD, List.of());
        RestrictedName retired = new RestrictedName(
                active.id(),
                active.name(),
                active.aliases(),
                active.listType(),
                active.matchRule(),
                active.qualifiers(),
                active.exceptions(),
                active.legalBasis(),
                active.owner(),
                active.reviewDate(),
                EntryStatus.RETIRED);

        assertThat(ids(List.of(retired), "zzbrand")).isEmpty();
    }

    @Test
    void aMatchBecomesASevereRestrictedNameSignalWithItsSpan() {
        RestrictedNameMatch match = RestrictedNameMatcher.build(
                        List.of(entry("RN-5", "zzbrand", List.of(), RestrictedMatchRule.CONTAINS_WORD, List.of())),
                        NORMALISER)
                .match(NORMALISER.normalise("my zzbrand"))
                .getFirst();

        assertThat(match.start()).isEqualTo(3);
        assertThat(match.end()).isEqualTo(10);
        assertThat(match.toSignal())
                .isEqualTo(new Signal(
                        SignalSource.RESTRICTED_NAME,
                        Category.RESTRICTED_NAME,
                        Severity.SEVERE,
                        1.0,
                        new EvidenceRef("RN-5", 3, 10)));
    }

    @Test
    void anObfuscatedNameMatchesThroughItsDerivedCandidates() {
        for (String obfuscated : SyntheticTokens.BRAND_OBFUSCATIONS) {
            assertThat(ids(List.of(BRAND), obfuscated)).as(obfuscated).containsExactly("RN-B");
        }
        assertThat(ids(List.of(BRAND), "zzbr4nd supporters")).containsExactly("RN-B");
        assertThat(ids(List.of(BRAND), "z.z.b.r.a.n.d supporters")).containsExactly("RN-B");
    }

    @Test
    void anExceptionPhraseCancelsTheHitsItCoversInEveryCandidate() {
        assertThat(ids(List.of(BRAND), "zzbrand fan club")).isEmpty();
        assertThat(ids(List.of(BRAND), "ZZBR4ND Fan Club")).isEmpty();
        assertThat(ids(List.of(BRAND), "zzbrand fan-club")).isEmpty();
        assertThat(ids(List.of(BRAND), "the zzbrand fan club members")).isEmpty();
        assertThat(ids(List.of(BRAND), "zzbrand fans")).containsExactly("RN-B");
    }

    @Test
    void anExceptionCancelsOnlyTheOccurrenceItCovers() {
        List<RestrictedNameMatch> found = matches(List.of(BRAND), "zzbrand fan club and zzbrand");

        assertThat(found).singleElement().satisfies(match -> {
            assertThat(match.start()).isEqualTo(21);
            assertThat(match.end()).isEqualTo(28);
        });
    }

    @Test
    void anExceptionCancelsOnlyItsOwnEntry() {
        RestrictedName other = entry("RN-O", "zzbrand", List.of(), RestrictedMatchRule.CONTAINS_WORD, List.of());

        assertThat(ids(List.of(BRAND, other), "zzbrand fan club")).containsExactly("RN-O");
    }

    @Test
    void theWholeWordRuleNeverFiresInsideALongerWord() {
        assertThat(ids(List.of(BRAND), "zzbrandy")).isEmpty();
        assertThat(ids(List.of(BRAND), "zzbrandy club")).isEmpty();
        assertThat(ids(List.of(BRAND), "prezzbrand club")).isEmpty();
    }

    @Test
    void inTheFlatCandidateANameMustBeTheWholeInput() {
        assertThat(ids(List.of(BRAND), "zzb rand")).containsExactly("RN-B");
        assertThat(ids(List.of(BRAND), "zzb rand club")).isEmpty();
    }

    @Test
    void aQualifierCountsWhenTheSameReadingHasTheName() {
        List<RestrictedName> entries = List.of(
                entry("RN-Q", "zzagency", List.of(), RestrictedMatchRule.CONTAINS_WITH_QUALIFIER, List.of("official")));

        assertThat(ids(entries, "zzag3ncy 0ffici4l")).containsExactly("RN-Q");
        assertThat(ids(entries, "zzag3ncy fans")).isEmpty();
    }

    @Test
    void anEntryMatchesOnceAcrossCandidatesAtItsFirstPrimaryHit() {
        List<RestrictedNameMatch> found = matches(List.of(BRAND), "zzbr4nd zzbrand");

        assertThat(found).singleElement().satisfies(match -> {
            assertThat(match.start()).isEqualTo(8);
            assertThat(match.end()).isEqualTo(15);
        });
        assertThat(matches(List.of(BRAND), "zzbr4nd club"))
                .singleElement()
                .satisfies(match -> assertThat(match.start()).isZero());
    }

    @Test
    void nearMissesNeverMatchBecauseNameMatchingIsNotFuzzy() {
        for (String nearMiss : List.of("zzbrend", "zzbrnd", "zzbrandd", "zzbarnd", "zbrand", "zzbran")) {
            assertThat(ids(List.of(BRAND), nearMiss)).as(nearMiss).isEmpty();
        }
    }

    @Test
    void matchingIsDeterministic() {
        RestrictedNameMatcher matcher = RestrictedNameMatcher.build(List.of(BRAND), NORMALISER);
        List<NormalisedText> candidates = NORMALISER.normalise("zzbr4nd supporters and zzbrand fan club");
        List<RestrictedNameMatch> first = matcher.match(candidates);

        for (int i = 0; i < 50; i++) {
            assertThat(matcher.match(candidates)).isEqualTo(first);
        }
        assertThat(first).extracting(match -> match.toSignal().score()).containsOnly(1.0);
    }

    @Test
    void refusesCandidatesThatDoNotStartWithThePrimary() {
        RestrictedNameMatcher matcher = RestrictedNameMatcher.build(List.of(BRAND), NORMALISER);
        List<NormalisedText> candidates = NORMALISER.normalise("zzbr4nd");

        assertThatThrownBy(() -> matcher.match(List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> matcher.match(candidates.subList(1, candidates.size())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** A row that skipped the loader can hold a spelling that normalises to nothing (zero-width alone). */
    @Test
    void anEmptySpellingIsRefusedByEntryAndFieldWithoutItsValue() {
        String empty = "\u200B";

        assertThatThrownBy(() -> RestrictedNameMatcher.build(
                        List.of(entry("RN-9", empty, List.of(), RestrictedMatchRule.CONTAINS_WORD, List.of())),
                        NORMALISER))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("name of entry RN-9 normalises to nothing");
        assertThatThrownBy(() -> RestrictedNameMatcher.build(
                        List.of(entry(
                                "RN-9",
                                SyntheticTokens.BRAND,
                                List.of("zzb", empty),
                                RestrictedMatchRule.CONTAINS_WORD,
                                List.of())),
                        NORMALISER))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("alias 2 of entry RN-9 normalises to nothing");
        assertThatThrownBy(() -> RestrictedNameMatcher.build(
                        List.of(entry(
                                "RN-9",
                                SyntheticTokens.BRAND,
                                List.of(),
                                RestrictedMatchRule.CONTAINS_WITH_QUALIFIER,
                                List.of(empty))),
                        NORMALISER))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("qualifier 1 of entry RN-9 normalises to nothing");
    }
}
