package za.co.screenwise.core.match;

import static org.assertj.core.api.Assertions.assertThat;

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
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;

class RestrictedNameMatcherTest {

    private static final Normaliser NORMALISER = new DefaultNormaliser();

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

    private static List<String> ids(List<RestrictedName> entries, String input) {
        return RestrictedNameMatcher.build(entries, NORMALISER)
                .match(NORMALISER.normalise(input).getFirst())
                .stream()
                .map(match -> match.entry().id())
                .toList();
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
                .match(NORMALISER.normalise("my zzbrand").getFirst())
                .getFirst();

        assertThat(match.start()).isEqualTo(3);
        assertThat(match.end()).isEqualTo(10);
        assertThat(match.toSignal())
                .isEqualTo(new Signal(
                        SignalSource.RESTRICTED_NAME,
                        Category.RESTRICTED_NAME,
                        Severity.SEVERE,
                        1.0,
                        new EvidenceRef("RN-5")));
    }
}
