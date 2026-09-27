package za.co.screenwise.app.lexicon;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ObjectNode;
import za.co.screenwise.app.lexicon.SnapshotRows.LexiconRow;
import za.co.screenwise.app.lexicon.SnapshotRows.PolicyProfileRow;
import za.co.screenwise.app.lexicon.SnapshotRows.RestrictedNameRow;
import za.co.screenwise.app.lexicon.SnapshotRows.VocabularyRow;
import za.co.screenwise.app.policy.PolicyProfileJsonFixture;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.LanguageTag;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.MatchMode;
import za.co.screenwise.core.data.RestrictedListType;
import za.co.screenwise.core.data.RestrictedMatchRule;
import za.co.screenwise.core.data.RestrictedName;
import za.co.screenwise.core.data.VocabularyKind;
import za.co.screenwise.core.policy.PolicyProfile;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

class SnapshotRowsTest {

    private static LexiconRow lexiconRow(String category, @Nullable String targetGroup) {
        return new LexiconRow(
                "LEX-zz-0002",
                "zzslurlongterm",
                List.of("zzslurlongterms"),
                List.of("en", "af"),
                category,
                targetGroup,
                "SEVERE",
                "ANYWHERE",
                1,
                List.of("zzslurlongterm museum"),
                "ACTIVE",
                "synthetic fixture",
                "notes");
    }

    @Test
    void mapsEveryLexiconColumn() {
        LexiconEntry entry = SnapshotRows.lexiconEntry(lexiconRow("HATE_SPEECH", "RACE"));

        assertThat(entry.id()).isEqualTo("LEX-zz-0002");
        assertThat(entry.term()).isEqualTo("zzslurlongterm");
        assertThat(entry.variants()).containsExactly("zzslurlongterms");
        assertThat(entry.languages()).containsExactly("en", "af");
        assertThat(entry.category()).isEqualTo(Category.HATE_SPEECH);
        assertThat(entry.targetGroup()).contains(TargetGroup.RACE);
        assertThat(entry.severity()).isEqualTo(Severity.SEVERE);
        assertThat(entry.matchMode()).isEqualTo(MatchMode.ANYWHERE);
        assertThat(entry.fuzzyTolerance()).isEqualTo(1);
        assertThat(entry.allowPhrases()).containsExactly("zzslurlongterm museum");
        assertThat(entry.status()).isEqualTo(EntryStatus.ACTIVE);
        assertThat(entry.provenance()).isEqualTo("synthetic fixture");
        assertThat(entry.notes()).isEqualTo("notes");
    }

    @Test
    void aUniversalRowReadsBackUniversal() {
        LexiconRow row = lexiconRow("PROFANITY", null);
        LexiconEntry entry = SnapshotRows.lexiconEntry(new LexiconRow(
                "LEX-all-0001",
                row.term(),
                row.variants(),
                List.of(LanguageTag.ALL),
                row.category(),
                row.targetGroup(),
                row.severity(),
                row.matchMode(),
                row.fuzzyTolerance(),
                row.allowPhrases(),
                row.status(),
                row.provenance(),
                row.notes()));

        assertThat(entry.languages()).containsExactly(LanguageTag.ALL);
        assertThat(entry.isUniversal()).isTrue();
    }

    @Test
    void aMissingTargetGroupIsEmpty() {
        LexiconEntry entry = SnapshotRows.lexiconEntry(lexiconRow("PROFANITY", null));

        assertThat(entry.targetGroup()).isEqualTo(Optional.empty());
    }

    @Test
    void anUnknownEnumValueFailsNamingTheRowAndColumnButNotTheValue() {
        assertThatThrownBy(() -> SnapshotRows.lexiconEntry(lexiconRow("zzbadword", null)))
                .isInstanceOf(SnapshotLoadException.class)
                .hasMessage("lexicon_entry LEX-zz-0002: category is not a known Category")
                .hasMessageNotContaining("zzbadword");
    }

    @Test
    void mapsEveryRestrictedNameColumn() {
        RestrictedName name = SnapshotRows.restrictedName(new RestrictedNameRow(
                "RN-0002",
                "zzagency",
                List.of("zzag"),
                "IMPERSONATION",
                "CONTAINS_WITH_QUALIFIER",
                List.of("official", "grants"),
                List.of("zzagency fan club"),
                "synthetic fixture",
                "engineering",
                LocalDate.of(2027, 1, 1),
                "ACTIVE"));

        assertThat(name.id()).isEqualTo("RN-0002");
        assertThat(name.name()).isEqualTo("zzagency");
        assertThat(name.aliases()).containsExactly("zzag");
        assertThat(name.listType()).isEqualTo(RestrictedListType.IMPERSONATION);
        assertThat(name.matchRule()).isEqualTo(RestrictedMatchRule.CONTAINS_WITH_QUALIFIER);
        assertThat(name.qualifiers()).containsExactly("official", "grants");
        assertThat(name.exceptions()).containsExactly("zzagency fan club");
        assertThat(name.legalBasis()).isEqualTo("synthetic fixture");
        assertThat(name.owner()).isEqualTo("engineering");
        assertThat(name.reviewDate()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(name.status()).isEqualTo(EntryStatus.ACTIVE);
    }

    @Test
    void anUnknownMatchRuleFails() {
        var row = new RestrictedNameRow(
                "RN-0001",
                "zzbrand",
                List.of(),
                "CLIENT_BRAND",
                "SOUNDS_LIKE",
                List.of(),
                List.of(),
                "synthetic fixture",
                "engineering",
                LocalDate.of(2027, 1, 1),
                "ACTIVE");

        assertThatThrownBy(() -> SnapshotRows.restrictedName(row))
                .isInstanceOf(SnapshotLoadException.class)
                .hasMessage("restricted_name RN-0001: match_rule is not a known RestrictedMatchRule");
    }

    @Test
    void groupsVocabularyTokensBySourceInRowOrder() {
        List<BenignVocabulary> vocabularies = SnapshotRows.vocabularies(List.of(
                new VocabularyRow("stokvel", "WORD", List.of("en"), "synthetic fixture", "n/a"),
                new VocabularyRow("zzname", "NAME", List.of("zu"), "names list", "CC-BY"),
                new VocabularyRow("club", "WORD", List.of("en"), "synthetic fixture", "n/a")));

        assertThat(vocabularies).hasSize(2);
        BenignVocabulary words = vocabularies.getFirst();
        assertThat(words.kind()).isEqualTo(VocabularyKind.WORD);
        assertThat(words.languages()).containsExactly("en");
        assertThat(words.source()).isEqualTo("synthetic fixture");
        assertThat(words.licence()).isEqualTo("n/a");
        assertThat(words.tokens()).containsExactly("stokvel", "club");
        assertThat(vocabularies.get(1).kind()).isEqualTo(VocabularyKind.NAME);
        assertThat(vocabularies.get(1).tokens()).containsExactly("zzname");
    }

    @Test
    void noVocabularyRowsMeansNoVocabularies() {
        assertThat(SnapshotRows.vocabularies(List.of())).isEmpty();
    }

    @Test
    void rowsNeverPrintTheirTerms() {
        assertThat(lexiconRow("PROFANITY", null).toString())
                .isEqualTo("LexiconRow[id=LEX-zz-0002]")
                .doesNotContain("zzslurlongterm");
        assertThat(new VocabularyRow("stokvel", "WORD", List.of("en"), "synthetic fixture", "n/a").toString())
                .doesNotContain("stokvel");
    }

    @Test
    void aPolicyProfileRowIsReadFromItsRules() {
        PolicyProfile strict = PolicyProfile.strictProfile();
        String rules = PolicyProfileJsonFixture.json(strict).toString();

        assertThat(SnapshotRows.policyProfile(new PolicyProfileRow("strict", 1, rules)))
                .isEqualTo(strict);
    }

    @Test
    void aPolicyProfileRowThatDoesNotParseFailsTheLoadNamingRowAndField() {
        ObjectNode rules = PolicyProfileJsonFixture.json(PolicyProfile.defaultProfile());
        rules.remove("uncertainty");
        PolicyProfileRow row = new PolicyProfileRow("default", 2, rules.toString());

        assertThatThrownBy(() -> SnapshotRows.policyProfile(row))
                .isInstanceOf(SnapshotLoadException.class)
                .hasMessage("policy_profile default version 2: rules.uncertainty is missing");
        assertThat(row.toString()).isEqualTo("PolicyProfileRow[name=default, version=2]");
    }
}
