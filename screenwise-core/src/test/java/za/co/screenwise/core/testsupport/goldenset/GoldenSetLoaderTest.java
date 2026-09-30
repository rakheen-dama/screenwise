package za.co.screenwise.core.testsupport.goldenset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import za.co.screenwise.core.data.DataProblem;
import za.co.screenwise.core.data.DataValidationException;
import za.co.screenwise.core.data.ParseResult;
import za.co.screenwise.core.engine.TextType;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

class GoldenSetLoaderTest {

    private static final String SOURCE = "golden-set/zz.jsonl";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    static final String VALID = "{\"id\":\"GS-ZZ-0001\",\"text\":\"zzb4dw0rd society\",\"textType\":\"GROUP_NAME\","
            + "\"profile\":\"default\",\"expectedVerdict\":\"BLOCK\","
            + "\"expectedCategories\":[{\"category\":\"HATE_SPEECH\",\"target\":\"NATIONALITY\",\"minSeverity\":\"HIGH\"}],"
            + "\"languages\":[\"en\",\"zu\"],\"tags\":[\"evasion\"],\"note\":\"synthetic\"}";

    private static ObjectNode valid() {
        return (ObjectNode) JSON.readTree(VALID);
    }

    private static ParseResult<GoldenItem> parse(String text) {
        return new GoldenSetLoader().parse(SOURCE, new StringReader(text));
    }

    private static ParseResult<GoldenItem> parse(ObjectNode node) {
        return parse(JSON.writeValueAsString(node) + "\n");
    }

    private static List<String> messages(ObjectNode node) {
        return parse(node).problems().stream().map(DataProblem::message).toList();
    }

    @Test
    void readsEveryField() {
        ParseResult<GoldenItem> result = parse(VALID + "\n");

        assertThat(result.problems()).isEmpty();
        assertThat(result.entries())
                .containsExactly(new GoldenItem(
                        "GS-ZZ-0001",
                        "zzb4dw0rd society",
                        TextType.GROUP_NAME,
                        "default",
                        Verdict.BLOCK,
                        List.of(new ExpectedCategory(
                                Category.HATE_SPEECH,
                                Optional.of(TargetGroup.NATIONALITY),
                                Optional.of(Severity.HIGH))),
                        List.of("en", "zu"),
                        Optional.empty(),
                        Set.of(GoldenTag.EVASION),
                        "synthetic"));
    }

    @Test
    void optionalFieldsMayBeLeftOut() {
        ObjectNode node = valid();
        node.remove("note");
        node.set("expectedCategories", JSON.createArrayNode());
        node.set("tags", JSON.createArrayNode());
        node.put("text", "");

        GoldenItem item = parse(node).entries().getFirst();

        assertThat(item.note()).isEmpty();
        assertThat(item.text()).isEmpty();
        assertThat(item.expectedCategories()).isEmpty();
    }

    @Test
    void anExpectedCategoryNeedsOnlyItsCategory() {
        ObjectNode node = valid();
        ArrayNode categories = JSON.createArrayNode();
        categories.addObject().put("category", "PROFANITY");
        node.set("expectedCategories", categories);

        assertThat(parse(node).entries().getFirst().expectedCategories())
                .containsExactly(new ExpectedCategory(Category.PROFANITY, Optional.empty(), Optional.empty()));
    }

    @Test
    void skipsBlankLinesButCountsThem() {
        ParseResult<GoldenItem> result = parse("\n" + VALID + "\n\n" + VALID.replace("0001", "0002") + "\n");

        assertThat(result.problems()).isEmpty();
        assertThat(result.entries()).extracting(GoldenItem::id).containsExactly("GS-ZZ-0001", "GS-ZZ-0002");
    }

    @Test
    void refusesAnOverlongLineBeforeParsingIt() {
        String line = "{\"id\":\"GS-1\",\"note\":\"" + "z".repeat(GoldenSetLoader.MAX_LINE_LENGTH) + "\"}";

        assertThat(parse(line + "\n").problems())
                .extracting(DataProblem::message)
                .containsExactly("line is longer than " + GoldenSetLoader.MAX_LINE_LENGTH + " characters");
    }

    @Test
    void acceptsAByteOrderMark() {
        assertThat(parse("\uFEFF" + VALID + "\n").problems()).isEmpty();
    }

    @Test
    void problemsNameFileLineAndId() {
        ObjectNode node = valid();
        node.put("expectedVerdict", "MAYBE");

        DataProblem problem =
                parse("\n" + JSON.writeValueAsString(node)).problems().getFirst();

        assertThat(problem.source()).isEqualTo(SOURCE);
        assertThat(problem.line()).isEqualTo(2);
        assertThat(problem.entryId()).contains("GS-ZZ-0001");
        assertThat(problem.message()).isEqualTo("expectedVerdict has an unknown value");
    }

    @Test
    void anItemWithAProblemIsLeftOut() {
        ObjectNode node = valid();
        node.put("expectedVerdict", "MAYBE");

        assertThat(parse(node).entries()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{",
                "[1,2]",
                "\"just a string\"",
                "{\"id\":\"GS-1\"} trailing",
                "{\"id\":\"GS-1\",\"id\":\"GS-2\"}"
            })
    void rejectsLinesThatAreNotOneJsonObject(String line) {
        assertThat(parse(line + "\n").problems())
                .extracting(DataProblem::message)
                .containsExactly("line is not one JSON object");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"id", "text", "textType", "profile", "expectedVerdict", "expectedCategories", "languages", "tags"
            })
    void rejectsAMissingRequiredField(String field) {
        ObjectNode node = valid();
        node.remove(field);

        assertThat(messages(node)).contains(field + " is required");
    }

    @ParameterizedTest
    @ValueSource(strings = {"id", "text", "textType", "profile", "expectedVerdict", "note"})
    void rejectsANonStringWhereAStringBelongs(String field) {
        ObjectNode node = valid();
        node.put(field, 7);

        assertThat(messages(node)).contains(field + " must be a string");
    }

    @ParameterizedTest
    @ValueSource(strings = {"expectedCategories", "languages", "tags"})
    void rejectsANonArrayWhereAnArrayBelongs(String field) {
        ObjectNode node = valid();
        node.put(field, "en");

        assertThat(messages(node)).containsExactly(field + " must be an array");
    }

    @Test
    void rejectsAnUnknownFieldWithoutNamingIt() {
        ObjectNode node = valid();
        node.put("zzbadword", "x");

        assertThat(messages(node)).containsExactly("item has an unknown field");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GS-", "GS-x1", "gs-1", "GS-ZZBADWORD-1", "LEX-zz-1", "GS-zz-1"})
    void rejectsAMalformedIdWithoutPrintingIt(String id) {
        ObjectNode node = valid();
        node.put("id", id);

        ParseResult<GoldenItem> result = parse(node);

        assertThat(result.problems())
                .extracting(DataProblem::message)
                .containsExactly("id must look like GS-[<SET>-]<number>");
        assertThat(result.problems().getFirst().entryId()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GS-1", "GS-000123", "GS-ZZ-0001", "GS-EN-12"})
    void acceptsIds(String id) {
        ObjectNode node = valid();
        node.put("id", id);

        assertThat(parse(node).problems()).isEmpty();
    }

    @Test
    void rejectsADuplicateIdAcrossFiles() {
        GoldenSetLoader loader = new GoldenSetLoader();
        loader.parse("golden-set/a.jsonl", new StringReader(VALID + "\n"));

        ParseResult<GoldenItem> second = loader.parse("golden-set/b.jsonl", new StringReader(VALID + "\n"));

        assertThat(second.problems())
                .extracting(DataProblem::toString)
                .containsExactly(
                        "golden-set/b.jsonl:1: [GS-ZZ-0001] duplicate id; first defined at golden-set/a.jsonl:1");
    }

    @Test
    void rejectsAnUnknownTextType() {
        ObjectNode node = valid();
        node.put("textType", "DISPLAY_NAME");

        assertThat(messages(node)).containsExactly("textType has an unknown value");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Default", "zz badword", "a-very-long-profile-name-that-goes-on-and-on"})
    void rejectsAMalformedProfile(String profile) {
        ObjectNode node = valid();
        node.put("profile", profile);

        assertThat(messages(node)).containsExactly("profile must be 1 to 32 lower-case letters, digits or hyphens");
    }

    @Test
    void rejectsAnUnknownCategory() {
        assertThat(messages(withCategory("{\"category\":\"PROFNITY\"}")))
                .containsExactly("expectedCategories[0].category has an unknown value");
    }

    @Test
    void rejectsAnUnknownTargetOrSeverity() {
        assertThat(messages(withCategory("{\"category\":\"INSULT\",\"target\":\"RACES\"}")))
                .containsExactly("expectedCategories[0].target has an unknown value");
        assertThat(messages(withCategory("{\"category\":\"INSULT\",\"minSeverity\":\"HUGE\"}")))
                .containsExactly("expectedCategories[0].minSeverity has an unknown value");
    }

    @Test
    void rejectsMinSeverityNone() {
        assertThat(messages(withCategory("{\"category\":\"INSULT\",\"minSeverity\":\"NONE\"}")))
                .containsExactly("expectedCategories[0].minSeverity must be LOW, MEDIUM, HIGH or SEVERE");
    }

    @Test
    void hateSpeechNeedsATarget() {
        assertThat(messages(withCategory("{\"category\":\"HATE_SPEECH\"}")))
                .containsExactly("expectedCategories[0].target is required for HATE_SPEECH");
    }

    @Test
    void rejectsAnExpectedCategoryWithAnUnknownField() {
        assertThat(messages(withCategory("{\"category\":\"INSULT\",\"zzbadword\":1}")))
                .containsExactly("expectedCategories[0] has an unknown field");
    }

    @Test
    void rejectsAnExpectedCategoryThatIsNotAnObject() {
        assertThat(messages(withCategory("\"INSULT\""))).containsExactly("expectedCategories[0] must be an object");
    }

    @Test
    void rejectsTheSameCategoryAndTargetTwice() {
        assertThat(messages(withCategory("{\"category\":\"INSULT\"},{\"category\":\"INSULT\"}")))
                .containsExactly("expectedCategories lists INSULT with the same target twice");
    }

    @Test
    void oneCategoryMayBeExpectedAgainstTwoTargets() {
        ObjectNode node = withCategory("{\"category\":\"HATE_SPEECH\",\"target\":\"RACE\"},"
                + "{\"category\":\"HATE_SPEECH\",\"target\":\"NATIONALITY\"}");

        assertThat(parse(node).entries().getFirst().expectedCategories()).hasSize(2);
    }

    @Test
    void groupNamesAreAtMostOneHundredCodePoints() {
        ObjectNode node = valid();
        node.put("text", "z".repeat(99) + "\uD835\uDD1F");
        assertThat(parse(node).problems()).isEmpty();

        node.put("text", "z".repeat(101));
        assertThat(messages(node)).containsExactly("text is longer than 100 code points, the GROUP_NAME limit");
    }

    @ParameterizedTest
    @ValueSource(strings = {"zu", "en-ZA", "und"})
    void aLocaleHintIsPassedToTheRequest(String hint) {
        ObjectNode node = valid();
        node.put("localeHint", hint);

        GoldenItem item = parse(node).entries().getFirst();

        assertThat(item.localeHint()).contains(hint);
        assertThat(item.request().localeHint()).contains(java.util.Locale.forLanguageTag(hint));
    }

    @ParameterizedTest
    @ValueSource(strings = {"english", "EN", "zzbadword", "tsotsitaal", "zxx-ZZZ"})
    void rejectsAMalformedLocaleHint(String hint) {
        ObjectNode node = valid();
        node.put("localeHint", hint);

        assertThat(messages(node)).containsExactly("localeHint must be a BCP 47 tag, such as zu or en-ZA");
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "[\"EN\"]", "[\"english\"]", "[\"zzbadword\"]", "[1]", "[\"en\",\"en\"]"})
    void rejectsBadLanguages(String languages) {
        ObjectNode node = valid();
        node.set("languages", JSON.readTree(languages));

        assertThat(messages(node)).containsExactly("languages must be one or more distinct printable language tags");
    }

    @ParameterizedTest
    @ValueSource(strings = {"und", "zxx"})
    void undeterminedAndNonLinguisticTextHaveTags(String tag) {
        ObjectNode node = valid();
        node.set("languages", JSON.readTree("[\"" + tag + "\"]"));

        assertThat(parse(node).problems()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"[\"TRAP\"]", "[\"funny\"]", "[1]", "[\"trap\",\"trap\"]"})
    void rejectsBadTags(String tags) {
        ObjectNode node = valid();
        node.set("tags", JSON.readTree(tags));

        assertThat(messages(node)).containsExactly("tags must be distinct values from the README list");
    }

    @Test
    void acceptsEveryDocumentedTag() {
        ObjectNode node = valid();
        node.set(
                "tags",
                JSON.readTree("[\"trap\",\"evasion\",\"codeswitch\",\"injection\",\"restricted\",\"regression\","
                        + "\"uncertainty\",\"agglutination\",\"codeswitch-af\",\"codeswitch-en\",\"context\",\"kaaps\","
                        + "\"mild\",\"political\",\"scam\",\"slang\",\"spacing\",\"targeted\",\"unicode\"]"));

        assertThat(parse(node).entries().getFirst().tags()).containsExactlyInAnyOrder(GoldenTag.values());
    }

    @Test
    void aTagIsWrittenWithHyphensNotUnderscores() {
        ObjectNode node = valid();
        node.set("tags", JSON.readTree("[\"codeswitch_en\"]"));

        assertThat(parse(node).problems()).isNotEmpty();
    }

    @Test
    void problemsNeverRepeatFieldValues() {
        ObjectNode node = valid();
        node.put("id", "zzbadword");
        node.put("textType", "zzbadword");
        node.put("profile", "zzbadword x");
        node.put("expectedVerdict", "zzbadword");
        node.set("languages", JSON.readTree("[\"zzbadword\"]"));
        node.set("tags", JSON.readTree("[\"zzbadword\"]"));
        node.set("expectedCategories", JSON.readTree("[{\"category\":\"zzbadword\",\"zzbadword\":1}]"));
        node.put("localeHint", "zzbadword");
        node.put("zzbadword", 1);
        String duplicateKey = "{\"id\":\"GS-1\",\"zzbadword\":1,\"zzbadword\":2}";

        ParseResult<GoldenItem> result =
                parse(JSON.writeValueAsString(node) + "\n{\"zzbadword\"\n" + duplicateKey + "\n\"zzbadword\"\n");

        assertThat(result.problems())
                .isNotEmpty()
                .allSatisfy(problem -> assertThat(problem.toString()).doesNotContainIgnoringCase("zzbadword"));
    }

    @Test
    void itemsPrintTheirIdOnly() {
        assertThat(parse(VALID).entries().getFirst()).hasToString("GoldenItem[id=GS-ZZ-0001]");
    }

    @Test
    void theRequestCarriesTextTypeAndProfile() {
        GoldenItem item = parse(VALID).entries().getFirst();

        assertThat(item.request().text()).isEqualTo("zzb4dw0rd society");
        assertThat(item.request().textType()).isEqualTo(TextType.GROUP_NAME);
        assertThat(item.request().policyProfile()).isEqualTo("default");
        assertThat(item.request().localeHint()).isEmpty();
    }

    private static ObjectNode withCategory(String entries) {
        ObjectNode node = valid();
        node.set("expectedCategories", JSON.readTree("[" + entries + "]"));
        return node;
    }

    @Test
    void loadAllReadsEveryJsonlFileOfADirectoryInNameOrder(@TempDir Path directory) throws IOException {
        Files.writeString(directory.resolve("b-set.jsonl"), VALID.replace("GS-ZZ-0001", "GS-ZZ-0003") + "\n");
        Files.writeString(
                directory.resolve("a-set.jsonl"), VALID + "\n\n" + VALID.replace("GS-ZZ-0001", "GS-ZZ-0002") + "\n");
        Files.writeString(directory.resolve("baseline.json"), "{\"version\":1,\"limits\":[]}");
        Files.writeString(directory.resolve("README.md"), "# not items");

        assertThat(GoldenSetLoader.loadAll(directory))
                .extracting(GoldenItem::id)
                .containsExactly("GS-ZZ-0001", "GS-ZZ-0002", "GS-ZZ-0003");
    }

    @Test
    void loadAllReportsEveryProblemOfEveryFileByFileAndIdOnly(@TempDir Path directory) throws IOException {
        Files.writeString(directory.resolve("a-set.jsonl"), VALID + "\n");
        Files.writeString(directory.resolve("b-set.jsonl"), VALID + "\n{\"id\":\"GS-ZZ-0009\"}\n");

        DataValidationException thrown =
                catchThrowableOfType(DataValidationException.class, () -> GoldenSetLoader.loadAll(directory));

        // The duplicate id, then each missing field of the short item.
        assertThat(thrown.problems()).extracting(DataProblem::source).containsOnly("b-set.jsonl");
        assertThat(thrown.problems())
                .extracting(DataProblem::entryId)
                .containsOnly(Optional.of("GS-ZZ-0001"), Optional.of("GS-ZZ-0009"));
        assertThat(thrown).hasMessageNotContaining("zzb4dw0rd");
    }
}
