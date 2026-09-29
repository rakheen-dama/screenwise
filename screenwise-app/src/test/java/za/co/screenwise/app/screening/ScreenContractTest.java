package za.co.screenwise.app.screening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import za.co.screenwise.app.decision.DecisionFixture;
import za.co.screenwise.app.decision.DecisionVerdict;
import za.co.screenwise.app.decision.RecommendedAction;
import za.co.screenwise.app.platform.StandaloneMvc;
import za.co.screenwise.app.security.ClientId;
import za.co.screenwise.core.ScreeningEngine;
import za.co.screenwise.core.engine.ReasonCode;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;
import za.co.screenwise.core.testsupport.ExampleData;
import za.co.screenwise.core.testsupport.goldenset.ExpectedCategory;
import za.co.screenwise.core.testsupport.goldenset.GoldenItem;

/**
 * The screen response contract (docs/design/03-api.md) for every synthetic golden item, through
 * MockMvc on the example data the prof-test stack seeds: every documented field and nothing else,
 * and nothing of the input, the matched terms or the evidence.
 */
class ScreenContractTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Pattern WORD_BREAK = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Set<String> RESPONSE_FIELDS =
            Set.of("decisionId", "verdict", "confidence", "categories", "reasonCodes", "recommendedAction", "versions");
    private static final Set<String> CATEGORY_FIELDS = Set.of("category", "target", "score", "severity");
    private static final Set<String> VERSION_FIELDS = Set.of("lexicon", "model", "policy");
    /** Every word the response can hold by itself: its field names and enum constants, split at underscores. */
    private static final Set<String> RESPONSE_VOCABULARY = Stream.of(
                    RESPONSE_FIELDS.stream(),
                    CATEGORY_FIELDS.stream(),
                    VERSION_FIELDS.stream(),
                    Stream.of(
                                    Category.values(),
                                    TargetGroup.values(),
                                    Severity.values(),
                                    ReasonCode.values(),
                                    DecisionVerdict.values(),
                                    RecommendedAction.values())
                            .flatMap(Arrays::stream)
                            .map(Enum::name))
            .flatMap(names -> names)
            .flatMap(name ->
                    WORD_BREAK.splitAsStream(name.toLowerCase(Locale.ROOT).replace('_', ' ')))
            .collect(Collectors.toUnmodifiableSet());

    private static final Map<String, String> ACTION_FOR_VERDICT =
            Map.of("ALLOW", "NONE", "BLOCK", "NONE", "REVIEW", "DEEP_REVIEW");

    private final MockMvc mvc = StandaloneMvc.of(new ScreenController(new ScreeningService(
            new ScreeningEngine(ExampleData.snapshot(7)),
            ResultCaches.small(),
            new DecisionFixture().writer(),
            Clock.fixed(Instant.parse("2026-09-29T10:15:30Z"), ZoneOffset.UTC),
            new ScreeningMetrics(new SimpleMeterRegistry()),
            ObservationRegistry.NOOP)));

    static Stream<GoldenItem> goldenItems() {
        return ExampleData.goldenItems().stream();
    }

    private String screen(GoldenItem item) throws Exception {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("text", item.text());
        body.put("textType", item.textType().name());
        body.put("policyProfile", item.profile());
        item.localeHint().ifPresent(hint -> body.put("localeHint", hint));
        return mvc.perform(post("/v1/screen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .requestAttr(ClientId.ATTRIBUTE, new ClientId("client-a"))
                        .content(JSON.writeValueAsString(body)))
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("goldenItems")
    void everyGoldenItemIsAnsweredWithEveryDocumentedFieldAndNoOther(GoldenItem item) throws Exception {
        JsonNode response = JSON.readTree(screen(item));

        assertThat(response.propertyNames()).containsExactlyInAnyOrderElementsOf(RESPONSE_FIELDS);
        assertThat(response.get("decisionId").asString())
                .isEqualTo(
                        UUID.fromString(response.get("decisionId").asString()).toString());
        String verdict = response.get("verdict").asString();
        assertThat(verdict).isEqualTo(item.expectedVerdict().name());
        assertThat(response.get("recommendedAction").asString()).isEqualTo(ACTION_FOR_VERDICT.get(verdict));
        assertThat(response.get("confidence").asDouble()).isBetween(0.0, 1.0);
        assertThat(response.get("reasonCodes").valueStream().map(JsonNode::asString))
                .isSubsetOf(Arrays.stream(ReasonCode.values()).map(Enum::name).toList());
        if (!verdict.equals("ALLOW")) {
            assertThat(response.get("reasonCodes").isEmpty())
                    .as("a BLOCK or REVIEW says why")
                    .isFalse();
        }
        JsonNode versions = response.get("versions");
        assertThat(versions.propertyNames()).containsExactlyInAnyOrderElementsOf(VERSION_FIELDS);
        assertThat(versions.get("lexicon").asLong()).isEqualTo(7);
        assertThat(versions.get("policy").asLong()).isPositive();
        assertThat(versions.get("model").asString()).isNotBlank();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("goldenItems")
    void everyCategoryIsReportedAndTheLabelledOnesAtTheirSeverity(GoldenItem item) throws Exception {
        List<JsonNode> categories =
                JSON.readTree(screen(item)).get("categories").valueStream().toList();

        assertThat(categories).allSatisfy(entry -> {
            assertThat(CATEGORY_FIELDS).containsAll(entry.propertyNames());
            assertThat(entry.get("score").asDouble()).isBetween(0.0, 1.0);
            Severity.valueOf(entry.get("severity").asString());
        });
        assertThat(categories.stream().map(entry -> entry.get("category").asString()))
                .containsAll(Arrays.stream(Category.values()).map(Enum::name).toList());
        for (ExpectedCategory expected : item.expectedCategories()) {
            assertThat(categories).as("%s: %s", item.id(), expected).anySatisfy(entry -> {
                assertThat(entry.get("category").asString())
                        .isEqualTo(expected.category().name());
                expected.target()
                        .ifPresent(target ->
                                assertThat(entry.get("target").asString()).isEqualTo(target.name()));
                Severity severity = Severity.valueOf(entry.get("severity").asString());
                expected.minSeverity()
                        .ifPresent(min -> assertThat(severity.isAtLeast(min)).isTrue());
                assertThat(entry.get("score").asDouble()).isPositive();
            });
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("goldenItems")
    void noAnswerContainsTheInputAMatchedTermAnEntryIdOrEvidence(GoldenItem item) throws Exception {
        String body = screen(item).toLowerCase(Locale.ROOT);

        // Whole words ("fan" is in "profanity"), and not the response's own vocabulary: an input word such as
        // "high" or "race" may appear as a severity or a target group without being echoed.
        assertThat(WORD_BREAK.splitAsStream(body))
                .as(item.id())
                .doesNotContainAnyElementsOf(WORD_BREAK
                        .splitAsStream(item.text().toLowerCase(Locale.ROOT))
                        .filter(word -> word.length() >= 3 && !RESPONSE_VOCABULARY.contains(word))
                        .toList());
        // Every synthetic lexicon term and restricted name starts with "zz".
        assertThat(body)
                .doesNotContain("zz")
                .doesNotContain("lex-")
                .doesNotContain("rn-")
                .doesNotContain("\"evidence\"")
                .doesNotContain("\"start\"")
                .doesNotContain("\"distance\"")
                .doesNotContain("\"source\"");
    }
}
