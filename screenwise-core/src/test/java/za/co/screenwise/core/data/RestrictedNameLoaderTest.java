package za.co.screenwise.core.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.StringReader;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class RestrictedNameLoaderTest {

    private static final String SOURCE = "restricted-names/restricted-names.csv";

    static final CsvFixture VALID = CsvFixture.of(
            RestrictedNameLoader.COLUMNS,
            "RN-0001",
            "zzbrand",
            "zzb",
            "CLIENT_BRAND",
            "CONTAINS_WORD",
            "",
            "zzbrand fan club",
            "synthetic fixture",
            "engineering",
            "2027-01-01",
            "ACTIVE");

    private static final CsvFixture QUALIFIED =
            VALID.with("match_rule", "CONTAINS_WITH_QUALIFIER").with("qualifiers", "official|support");

    private static ParseResult<RestrictedName> parse(CsvFixture fixture) throws Exception {
        return RestrictedNameLoader.parse(SOURCE, fixture.reader());
    }

    private static List<String> messages(CsvFixture fixture) throws Exception {
        return parse(fixture).problems().stream().map(DataProblem::message).toList();
    }

    @Test
    void readsEveryColumn() throws Exception {
        ParseResult<RestrictedName> result = parse(QUALIFIED);

        assertThat(result.problems()).isEmpty();
        assertThat(result.entries())
                .containsExactly(new RestrictedName(
                        "RN-0001",
                        "zzbrand",
                        List.of("zzb"),
                        RestrictedListType.CLIENT_BRAND,
                        RestrictedMatchRule.CONTAINS_WITH_QUALIFIER,
                        List.of("official", "support"),
                        List.of("zzbrand fan club"),
                        "synthetic fixture",
                        "engineering",
                        LocalDate.of(2027, 1, 1),
                        EntryStatus.ACTIVE));
    }

    @Test
    void loadReturnsOnlyActiveRows() throws Exception {
        String text = VALID.text()
                + VALID.with("id", "RN-0002").with("status", "DRAFT").row() + "\n";

        assertThat(RestrictedNameLoader.load(SOURCE, new StringReader(text)))
                .extracting(RestrictedName::id)
                .containsExactly("RN-0001");
    }

    @Test
    void loadThrowsOnAnyProblem() {
        assertThatThrownBy(() -> RestrictedNameLoader.load(
                        SOURCE, VALID.with("legal_basis", "").reader()))
                .isInstanceOf(DataValidationException.class)
                .hasMessageContaining(SOURCE + ":2: [RN-0001] column legal_basis is required");
    }

    @ParameterizedTest
    @ValueSource(strings = {"id", "name", "list_type", "match_rule", "legal_basis", "owner", "review_date", "status"})
    void rejectsAMissingRequiredField(String column) throws Exception {
        assertThat(messages(VALID.with(column, ""))).contains("column " + column + " is required");
    }

    @Test
    void missingLegalBasisIsRejected() throws Exception {
        assertThat(messages(VALID.with("legal_basis", ""))).containsExactly("column legal_basis is required");
    }

    @ParameterizedTest
    @ValueSource(strings = {"RN-", "RN-x1", "rn-1", "RN-zz-1", "LEX-zz-1", "RN-zzbrand-1"})
    void rejectsAMalformedId(String id) throws Exception {
        assertThat(messages(VALID.with("id", id))).containsExactly("id must look like RN-<number>");
    }

    @Test
    void aMalformedIdIsNotRepeatedInTheProblem() throws Exception {
        assertThat(parse(VALID.with("id", "RN-zzbrand-1")).problems().getFirst().toString())
                .doesNotContain("zzbrand");
    }

    @Test
    void rejectsADuplicateId() throws Exception {
        ParseResult<RestrictedName> result =
                RestrictedNameLoader.parse(SOURCE, new StringReader(VALID.textWithSecondRow("RN-0001")));

        assertThat(result.problems())
                .extracting(DataProblem::message)
                .containsExactly("duplicate id; first defined at " + SOURCE + ":2");
    }

    @ParameterizedTest
    @CsvSource({"list_type, BRAND", "match_rule, CONTAINS", "status, LIVE"})
    void rejectsUnknownEnumValues(String column, String value) throws Exception {
        assertThat(messages(VALID.with(column, value))).containsExactly("column " + column + " has an unknown value");
    }

    @Test
    void theQualifierRuleNeedsQualifiers() throws Exception {
        assertThat(messages(QUALIFIED.with("qualifiers", "")))
                .containsExactly("qualifiers are required for CONTAINS_WITH_QUALIFIER");
    }

    @ParameterizedTest
    @ValueSource(strings = {"EXACT", "CONTAINS_WORD"})
    void otherRulesRefuseQualifiers(String rule) throws Exception {
        assertThat(messages(QUALIFIED.with("match_rule", rule)))
                .containsExactly("qualifiers are only used by CONTAINS_WITH_QUALIFIER");
    }

    @Test
    void rejectsAnExceptionWithoutTheNameOrAnAlias() throws Exception {
        assertThat(messages(VALID.with("exceptions", "zzbrand fan club|river club")))
                .containsExactly("every exception must contain the name or an alias");
    }

    @Test
    void anExceptionMayContainAnAliasInAnyCase() throws Exception {
        assertThat(messages(VALID.with("name", "ZzBrand").with("exceptions", "ZZB Fans")))
                .isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"2027-02-30", "2027-1-1", "01/01/2027", "+2027-01-01", "tomorrow"})
    void rejectsABadReviewDate(String date) throws Exception {
        assertThat(messages(VALID.with("review_date", date))).containsExactly("review_date must be a date, YYYY-MM-DD");
    }

    @Test
    void namesNeverPrintThemselves() throws Exception {
        assertThat(parse(VALID).entries().getFirst()).hasToString("RestrictedName[id=RN-0001]");
    }
}
