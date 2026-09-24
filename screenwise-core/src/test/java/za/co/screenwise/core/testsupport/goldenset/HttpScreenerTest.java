package za.co.screenwise.core.testsupport.goldenset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import za.co.screenwise.core.engine.ScreeningRequest;
import za.co.screenwise.core.engine.TextType;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.engine.Versions;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/** Runs against the JDK's in-process HTTP server; no Spring, no container, no network beyond loopback. */
class HttpScreenerTest {

    private static final String RESPONSE = "{\"decisionId\":\"01JD8\",\"verdict\":\"BLOCK\",\"confidence\":0.97,"
            + "\"categories\":["
            + "{\"category\":\"HATE_SPEECH\",\"target\":\"NATIONALITY\",\"score\":0.9,\"severity\":\"SEVERE\"},"
            + "{\"category\":\"PROFANITY\",\"score\":0.02,\"severity\":\"NONE\"},"
            + "{\"category\":\"FUTURE_CATEGORY\",\"score\":0.9,\"severity\":\"HIGH\"},"
            + "{\"category\":\"INSULT\",\"target\":\"FUTURE_TARGET\",\"score\":0.6,\"severity\":\"MEDIUM\"}],"
            + "\"reasonCodes\":[\"LEXICON_SEVERE\"],\"recommendedAction\":\"NONE\","
            + "\"versions\":{\"lexicon\":412,\"model\":\"ngram-2026.09.1\",\"policy\":17}}";

    private final AtomicReference<String> requestBody = new AtomicReference<>("");
    private final AtomicReference<String> authorization = new AtomicReference<>("");
    private final AtomicReference<String> path = new AtomicReference<>("");
    private HttpServer server = start(200, RESPONSE);

    private HttpServer start(int status, String response) {
        try {
            HttpServer started = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            started.createContext("/", exchange -> {
                path.set(exchange.getRequestURI().getPath());
                requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                String auth = exchange.getRequestHeaders().getFirst("Authorization");
                authorization.set(auth == null ? "" : auth);
                byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(status, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            });
            started.start();
            return started;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private void restart(int status, String response) {
        server.stop(0);
        server = start(status, response);
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private HttpScreener screener(Optional<String> token) {
        return new HttpScreener(
                URI.create("http://localhost:" + server.getAddress().getPort() + "/"), token, Duration.ofSeconds(5));
    }

    private static ScreeningRequest request() {
        return new ScreeningRequest(
                "zzbadword club", TextType.GROUP_NAME, Optional.of(Locale.forLanguageTag("zu-ZA")), "default");
    }

    @Test
    void mapsVerdictKnownFindingsAndVersions() {
        try (HttpScreener screener = screener(Optional.empty())) {
            Observed observed = screener.apply(request());

            assertThat(observed.verdict()).isEqualTo(Verdict.BLOCK);
            assertThat(observed.findings())
                    .containsExactly(
                            new Finding(Category.HATE_SPEECH, Optional.of(TargetGroup.NATIONALITY), Severity.SEVERE),
                            new Finding(Category.INSULT, Optional.empty(), Severity.MEDIUM));
            assertThat(observed.versions()).contains(new Versions(412, "ngram-2026.09.1", 17));
        }
    }

    @Test
    void postsTheRequestToV1Screen() {
        try (HttpScreener screener = screener(Optional.empty())) {
            screener.apply(request());
        }

        JsonNode body = JsonMapper.builder().build().readTree(requestBody.get());
        assertThat(path.get()).isEqualTo("/v1/screen");
        assertThat(body.get("text").stringValue()).isEqualTo("zzbadword club");
        assertThat(body.get("textType").stringValue()).isEqualTo("GROUP_NAME");
        assertThat(body.get("policyProfile").stringValue()).isEqualTo("default");
        assertThat(body.get("localeHint").stringValue()).isEqualTo("zu-ZA");
        assertThat(authorization.get()).isEmpty();
    }

    @Test
    void sendsABearerTokenWhenGiven() {
        try (HttpScreener screener = screener(Optional.of("test-token"))) {
            screener.apply(request());
        }

        assertThat(authorization.get()).isEqualTo("Bearer test-token");
    }

    @Test
    void leavesOutAnAbsentLocaleHint() {
        try (HttpScreener screener = screener(Optional.empty())) {
            screener.apply(new ScreeningRequest("club", TextType.GROUP_NAME, "default"));
        }

        assertThat(JsonMapper.builder().build().readTree(requestBody.get()).has("localeHint"))
                .isFalse();
    }

    @Test
    void anErrorStatusFailsWithTheStatusOnly() {
        restart(500, "{\"detail\":\"could not screen zzbadword club\"}");

        try (HttpScreener screener = screener(Optional.empty())) {
            assertThatThrownBy(() -> screener.apply(request()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("POST /v1/screen returned HTTP 500");
        }
    }

    @Test
    void aBodyThatIsNotJsonFailsWithoutQuotingIt() {
        restart(200, "zzbadword <html>");

        try (HttpScreener screener = screener(Optional.empty())) {
            assertThatThrownBy(() -> screener.apply(request()))
                    .hasMessage("POST /v1/screen returned a body that is not JSON")
                    .hasNoCause();
        }
    }

    @Test
    void aResponseWithoutAKnownVerdictFails() {
        restart(200, "{\"verdict\":\"MAYBE\"}");

        try (HttpScreener screener = screener(Optional.empty())) {
            assertThatThrownBy(() -> screener.apply(request())).hasMessage("POST /v1/screen returned no known verdict");
        }
    }

    @Test
    void aModelVersionOutsideTheClosedShapeIsDropped() {
        restart(200, "{\"verdict\":\"ALLOW\",\"versions\":{\"lexicon\":1,\"model\":\"zzbadword club\",\"policy\":1}}");

        try (HttpScreener screener = screener(Optional.empty())) {
            assertThat(screener.apply(request()).versions()).isEmpty();
        }
    }

    @Test
    void anOversizedResponseFailsWithoutReadingItAll() {
        restart(200, "{\"verdict\":\"ALLOW\",\"pad\":\"" + "z".repeat(HttpScreener.MAX_RESPONSE_BYTES) + "\"}");

        try (HttpScreener screener = screener(Optional.empty())) {
            assertThatThrownBy(() -> screener.apply(request()))
                    .hasMessage("POST /v1/screen returned more than " + HttpScreener.MAX_RESPONSE_BYTES + " bytes");
        }
    }

    @Test
    void refusesToSendATokenInClearToAnotherHost() {
        assertThatThrownBy(() -> new HttpScreener(
                        URI.create("http://staging.example"), Optional.of("test-token"), Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("a bearer token needs https, or http to a loopback host");
        new HttpScreener(URI.create("https://staging.example"), Optional.of("test-token"), Duration.ofSeconds(1))
                .close();
        new HttpScreener(URI.create("http://127.0.0.1:8081"), Optional.of("test-token"), Duration.ofSeconds(1)).close();
    }

    @Test
    void refusesATokenThatWouldBreakTheHeader() {
        assertThatThrownBy(() -> new HttpScreener(
                        URI.create("http://localhost"), Optional.of("abc\r\nX-Evil: 1"), Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("a bearer token must be visible ASCII with no spaces")
                .hasMessageNotContaining("abc");
    }

    @Test
    void missingCategoriesAndBadVersionsAreTolerated() {
        restart(200, "{\"verdict\":\"ALLOW\",\"versions\":{\"lexicon\":0,\"model\":\"m\",\"policy\":1}}");

        try (HttpScreener screener = screener(Optional.empty())) {
            Observed observed = screener.apply(request());

            assertThat(observed.findings()).isEmpty();
            assertThat(observed.versions()).isEmpty();
        }
    }

    @Test
    void anUnreachableServiceFailsNamingTheFailureKind() {
        server.stop(0);

        try (HttpScreener screener = screener(Optional.empty())) {
            assertThatThrownBy(() -> screener.apply(request()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageStartingWith("POST /v1/screen failed: ");
        }
    }

    @Test
    void theHarnessRunsThroughTheApiAndNamesAFailingItem() {
        List<GoldenItem> items = List.of(GoldenSetHarnessTest.item("GS-1", Verdict.BLOCK, List.of(), "en"));
        try (HttpScreener screener = screener(Optional.empty())) {
            GoldenSetRun run = GoldenSetHarness.runObserved(items, screener);

            assertThat(run.outcomes().getFirst().observed().verdict()).isEqualTo(Verdict.BLOCK);
            assertThat(run.versions()).containsExactly(new Versions(412, "ngram-2026.09.1", 17));
        }

        restart(503, "");
        try (HttpScreener screener = screener(Optional.empty())) {
            assertThatThrownBy(() -> GoldenSetHarness.runObserved(items, screener))
                    .hasMessage("screening golden item GS-1 failed")
                    .hasRootCauseMessage("POST /v1/screen returned HTTP 503");
        }
    }
}
