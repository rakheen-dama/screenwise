package za.co.screenwise.app.screening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;
import za.co.screenwise.app.decision.DecisionFixture;
import za.co.screenwise.app.decision.DecisionResponse;
import za.co.screenwise.app.decision.DecisionWriter;
import za.co.screenwise.app.platform.Redacted;
import za.co.screenwise.app.platform.StandaloneMvc;
import za.co.screenwise.app.security.ClientId;
import za.co.screenwise.core.ScreeningEngine;
import za.co.screenwise.core.SnapshotBuilder;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.MatchMode;
import za.co.screenwise.core.data.VocabularyKind;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;

/**
 * The first call through MockMvc with the real engine on synthetic data and a writer that is never
 * started, so every decision stays pending and can be inspected.
 */
class ScreenControllerTest {

    private static final Instant NOW = Instant.parse("2026-09-25T10:15:30Z");
    private static final ClientId CLIENT = new ClientId("client-a");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final DecisionFixture decisions = new DecisionFixture();
    private final DecisionWriter writer = decisions.writer();
    private final ScreeningEngine engine = new ScreeningEngine(new SnapshotBuilder(7)
            .lexicon(List.of(new LexiconEntry(
                    "LEX-zz-0001",
                    "zzbadword",
                    List.of(),
                    List.of("en"),
                    Category.PROFANITY,
                    Optional.empty(),
                    Severity.HIGH,
                    MatchMode.WHOLE_WORD,
                    0,
                    List.of(),
                    EntryStatus.ACTIVE,
                    "synthetic fixture",
                    "")))
            .vocabularies(List.of(new BenignVocabulary(
                    VocabularyKind.WORD,
                    List.of("en"),
                    "synthetic",
                    "none",
                    List.of("riverbank", "runners", "club", "society"))))
            .build());
    private final MockMvc mvc = StandaloneMvc.of(new ScreenController(new ScreeningService(
            engine,
            ResultCaches.small(),
            writer,
            Clock.fixed(NOW, ZoneOffset.UTC),
            new ScreeningMetrics(new SimpleMeterRegistry()),
            ObservationRegistry.NOOP)));

    private ResultActions screen(String json) throws Exception {
        return mvc.perform(post("/v1/screen")
                .contentType(MediaType.APPLICATION_JSON)
                .requestAttr(ClientId.ATTRIBUTE, CLIENT)
                .content(json));
    }

    private static String body(String text) {
        return "{\"text\":" + JSON.writeValueAsString(text)
                + ",\"textType\":\"GROUP_NAME\",\"policyProfile\":\"default\"}";
    }

    @Test
    void aBenignNameIsAllowedWithTheDocumentedShape() throws Exception {
        screen(body("Riverbank Runners Club"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.decisionId").isString())
                .andExpect(jsonPath("$.verdict").value("ALLOW"))
                .andExpect(jsonPath("$.confidence").value(1.0))
                .andExpect(jsonPath("$.categories.length()").value(Category.values().length))
                .andExpect(jsonPath("$.categories[*].severity", everyItem(is("NONE"))))
                .andExpect(jsonPath("$.reasonCodes").isEmpty())
                .andExpect(jsonPath("$.recommendedAction").value("NONE"))
                .andExpect(jsonPath("$.versions.lexicon").value(7))
                .andExpect(jsonPath("$.versions.model").value("none"))
                .andExpect(jsonPath("$.versions.policy").value(1))
                .andExpect(jsonPath("$.rationale").doesNotExist());
    }

    @Test
    void aLexiconTermIsBlockedWithoutEchoingTheTextOrTheEntry() throws Exception {
        screen(body("zzbadword society"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verdict").value("BLOCK"))
                .andExpect(jsonPath("$.reasonCodes[0]").value("CATEGORY_THRESHOLD"))
                .andExpect(jsonPath("$.categories[0].category").value("PROFANITY"))
                .andExpect(jsonPath("$.categories[0].severity").value("HIGH"))
                .andExpect(content().string(not(containsString("zzbadword"))))
                .andExpect(content().string(not(containsString("society"))))
                .andExpect(content().string(not(containsString("LEX-"))));
    }

    @Test
    void unknownTokensGoToReviewWithDeepReviewRecommended() throws Exception {
        screen(body("qwxv plonk zzyzx"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verdict").value("REVIEW"))
                .andExpect(jsonPath("$.recommendedAction").value("DEEP_REVIEW"));
    }

    @Test
    void theDecisionIsHandedToTheWriterForTheCallersClient() throws Exception {
        String response = screen("{\"text\":\"Riverbank Runners Club\",\"textType\":\"GROUP_NAME\","
                        + "\"localeHint\":\"zu-ZA\",\"clientRef\":\"grp-1\"}")
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        UUID id = UUID.fromString(JSON.readTree(response).get("decisionId").asString());

        var record = decisions.pending(id).orElseThrow();
        assertThat(record.clientId()).isEqualTo("client-a");
        assertThat(record.createdAt()).isEqualTo(NOW);
        assertThat(record.request().policyProfile()).as("default profile").isEqualTo("default");
        assertThat(record.request().localeHint()).map(Locale::toLanguageTag).contains("zu-ZA");
        assertThat(record.request().text()).isEqualTo("Riverbank Runners Club");
    }

    @Test
    void exactlyTheMaximumLengthIsAccepted() throws Exception {
        screen(body("a".repeat(100))).andExpect(status().isOk());
        // 100 code points, 200 chars: the cap counts code points.
        screen(body("😀".repeat(100))).andExpect(status().isOk());
    }

    static Stream<Arguments> acceptedAsSent() {
        return Stream.of(
                Arguments.of("combining marks, NFC", "Vho\u1E71ho Ma\u0161obane Kl\u00EAin"),
                Arguments.of("combining marks, NFD", "Vhot\u032Dho Mas\u030Cobane Kle\u0302in"),
                Arguments.of("ZWJ emoji sequence", "Runners \uD83D\uDC69\u200D\uD83D\uDC67 Club"),
                Arguments.of("zero-width space", "River\u200Bbank Club"),
                Arguments.of("right-to-left mark", "\u200FRiverbank Club"),
                Arguments.of("mixed scripts", "Riverbank \u0420\u0443\u043D Club \u05D0"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("acceptedAsSent")
    void unicodeTheNormaliserHandlesIsAcceptedAndStoredExactlyAsSent(String name, String text) throws Exception {
        String response = screen(body(text))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        UUID id = UUID.fromString(JSON.readTree(response).get("decisionId").asString());

        assertThat(decisions.pending(id).orElseThrow().request().text()).isEqualTo(text);
    }

    static Stream<Arguments> invalid() {
        return Stream.of(
                Arguments.of("{\"textType\":\"GROUP_NAME\"}", "text is required."),
                Arguments.of(body(""), "text must not be blank."),
                Arguments.of(body(" \t "), "text must not be blank."),
                Arguments.of(body("\u00A0\u2007\u202F"), "text must not be blank."),
                Arguments.of(
                        body("zzbadword " + "a".repeat(91)), "text must be at most 100 code points for GROUP_NAME."),
                Arguments.of(body("zzbad" + "😀".repeat(96)), "text must be at most 100 code points for GROUP_NAME."),
                Arguments.of(body("zzbadword\u0000club"), "text must not contain control characters."),
                Arguments.of(body("zzbadword\u0085club"), "text must not contain control characters."),
                Arguments.of(
                        "{\"text\":\"zzbadword\\ud800\",\"textType\":\"GROUP_NAME\"}",
                        "text must not contain unpaired surrogates."),
                Arguments.of("{\"text\":\"zzbadword\"}", "textType is required."),
                Arguments.of(
                        "{\"text\":\"zzbadword\",\"textType\":\"zzbadword\"}", "textType is not a known text type."),
                Arguments.of(
                        "{\"text\":\"zzbadword\",\"textType\":\"group_name\"}", "textType is not a known text type."),
                Arguments.of(
                        "{\"text\":\"zzbadword\",\"textType\":\"GROUP_NAME\",\"policyProfile\":\"zzbadword\"}",
                        "policyProfile is not a known policy profile."),
                Arguments.of(
                        "{\"text\":\"zzbadword\",\"textType\":\"GROUP_NAME\",\"localeHint\":\"zz_bad word\"}",
                        "localeHint must be a BCP 47 language tag."),
                Arguments.of(
                        "{\"text\":\"zzbadword\",\"textType\":\"GROUP_NAME\",\"localeHint\":\"\"}",
                        "localeHint must be a BCP 47 language tag."),
                Arguments.of(
                        "{\"text\":\"zzbadword\",\"textType\":\"GROUP_NAME\",\"clientRef\":\"" + "r".repeat(129)
                                + "\"}",
                        "clientRef must be at most 128 characters."),
                Arguments.of("{\"text\":\"zzbadword", "The request body is not valid JSON of the expected shape."),
                Arguments.of("{\"text\":[\"zzbadword\"]}", "The request body is not valid JSON of the expected shape."),
                Arguments.of("", "The request body is not valid JSON of the expected shape."));
    }

    @ParameterizedTest
    @MethodSource("invalid")
    void eachValidationRuleIs400ProblemDetailsNamingTheRuleNotTheValue(String json, String detail) throws Exception {
        screen(json)
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value(detail))
                .andExpect(content().string(not(containsString("zzbad"))));
        assertThat(decisions.queued()).as("nothing screened or written").isZero();
    }

    @Test
    void clientRefIsCappedInCodePoints() throws Exception {
        // 128 code points, 256 chars.
        String ref = "\uD83D\uDE00".repeat(128);
        screen("{\"text\":\"Riverbank Runners Club\",\"textType\":\"GROUP_NAME\",\"clientRef\":\"" + ref + "\"}")
                .andExpect(status().isOk());
    }

    @Test
    void aBodyThatIsNotJsonIs415() throws Exception {
        mvc.perform(post("/v1/screen")
                        .contentType(MediaType.TEXT_PLAIN)
                        .requestAttr(ClientId.ATTRIBUTE, CLIENT)
                        .content("zzbadword"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.detail").value("The request body must be application/json."))
                .andExpect(content().string(not(containsString("text/plain"))))
                .andExpect(content().string(not(containsString("zzbadword"))));
    }

    @Test
    void anotherMethodIs405ProblemDetailsNamingTheAllowedMethodNotTheOneSent() throws Exception {
        mvc.perform(get("/v1/screen").requestAttr(ClientId.ATTRIBUTE, CLIENT))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string(HttpHeaders.ALLOW, "POST"))
                .andExpect(jsonPath("$.status").value(405))
                .andExpect(jsonPath("$.detail")
                        .value("This method is not allowed here; the Allow header lists those that are."))
                .andExpect(content().string(not(containsString("GET"))));
    }

    @Test
    void aClientThatAcceptsOnlyAnotherMediaTypeGets406ProblemDetails() throws Exception {
        mvc.perform(post("/v1/screen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_HTML)
                        .requestAttr(ClientId.ATTRIBUTE, CLIENT)
                        .content(body("Riverbank Runners Club")))
                .andExpect(status().isNotAcceptable())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(406))
                .andExpect(
                        jsonPath("$.detail").value("Responses are application/json; the Accept header must allow it."))
                .andExpect(content().string(not(containsString("text/html"))));
        assertThat(decisions.queued()).as("nothing screened or written").isZero();
    }

    @Test
    void aClientThatAcceptsOnlyJsonStillGetsProblemDetailsForAnError() throws Exception {
        mvc.perform(post("/v1/screen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .requestAttr(ClientId.ATTRIBUTE, CLIENT)
                        .content(body("")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("text must not be blank."));
    }

    @Test
    void theRequestBodyPrintsWithoutItsText() {
        var body = new ScreenRequestBody(Redacted.of("zzbadword"), "GROUP_NAME", null, null, null);

        assertThat(body.toString()).doesNotContain("zzbadword");
    }

    @Test
    void aPayloadThatSurvivesValidationButBreaksTheEngineIs500WithoutDetail() throws Exception {
        var broken =
                new ScreeningService(
                        engine,
                        ResultCaches.small(),
                        writer,
                        Clock.fixed(NOW, ZoneOffset.UTC),
                        new ScreeningMetrics(new SimpleMeterRegistry()),
                        ObservationRegistry.NOOP) {
                    @Override
                    public DecisionResponse screen(ClientId client, ScreenRequestBody body) {
                        throw new IllegalStateException("zzbadword leaked into a message");
                    }
                };
        StandaloneMvc.of(new ScreenController(broken))
                .perform(post("/v1/screen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .requestAttr(ClientId.ATTRIBUTE, CLIENT)
                        .content(body("zzbadword")))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("The request could not be processed."))
                .andExpect(content().string(not(containsString("zzbadword"))));
    }
}
