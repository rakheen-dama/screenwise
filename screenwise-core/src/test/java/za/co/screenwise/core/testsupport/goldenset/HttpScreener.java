package za.co.screenwise.core.testsupport.goldenset;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import za.co.screenwise.core.engine.ScreeningRequest;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.engine.Versions;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * Screens through a running service: {@code POST <base>/v1/screen} (docs/design/03-api.md), so the
 * same golden-set run works in-process and against {@code prof-test} or staging. Pass it to
 * {@link GoldenSetHarness#runObserved}.
 *
 * <p>Categories of severity NONE are checks that found nothing and are dropped, as in
 * {@link Observed#of}; categories, targets and severities this build does not know are ignored,
 * as the API tells clients to. Failures report the HTTP status only, never a body, which could
 * quote the screened text.
 */
public final class HttpScreener implements Function<ScreeningRequest, Observed>, AutoCloseable {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final URI endpoint;
    private final Optional<String> bearerToken;
    private final Duration timeout;
    private final HttpClient client;

    /**
     * @param baseUrl the service root, such as {@code http://localhost:8081}
     * @param bearerToken sent as {@code Authorization: Bearer ...} when present
     * @param timeout per request
     */
    public HttpScreener(URI baseUrl, Optional<String> bearerToken, Duration timeout) {
        String base = baseUrl.toString();
        this.endpoint = URI.create((base.endsWith("/") ? base.substring(0, base.length() - 1) : base) + "/v1/screen");
        this.bearerToken = Objects.requireNonNull(bearerToken, "bearerToken");
        this.timeout = Objects.requireNonNull(timeout, "timeout");
        this.client = HttpClient.newBuilder().connectTimeout(timeout).build();
    }

    @Override
    public Observed apply(ScreeningRequest request) {
        HttpRequest.Builder http = HttpRequest.newBuilder(endpoint)
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body(request), StandardCharsets.UTF_8));
        bearerToken.ifPresent(token -> http.header("Authorization", "Bearer " + token));
        HttpResponse<String> response;
        try {
            response = client.send(http.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(
                    "POST /v1/screen failed: " + e.getClass().getSimpleName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("POST /v1/screen was interrupted", e);
        }
        if (response.statusCode() / 100 != 2) {
            throw new IllegalStateException("POST /v1/screen returned HTTP " + response.statusCode());
        }
        return observed(response.body());
    }

    @Override
    public void close() {
        client.close();
    }

    private static String body(ScreeningRequest request) {
        ObjectNode body = JSON.createObjectNode()
                .put("text", request.text())
                .put("textType", request.textType().name())
                .put("policyProfile", request.policyProfile());
        request.localeHint().ifPresent(locale -> body.put("localeHint", locale.toLanguageTag()));
        return JSON.writeValueAsString(body);
    }

    private static Observed observed(String body) {
        JsonNode root;
        try {
            root = JSON.readTree(body);
        } catch (JacksonException e) {
            // Jackson's message quotes the body.
            throw new IllegalStateException("POST /v1/screen returned a body that is not JSON");
        }
        Verdict verdict = root == null ? null : constant(root.get("verdict"), Verdict.class);
        if (verdict == null) {
            throw new IllegalStateException("POST /v1/screen returned no known verdict");
        }
        List<Finding> findings = new ArrayList<>();
        JsonNode categories = root.get("categories");
        if (categories != null && categories.isArray()) {
            for (JsonNode entry : categories) {
                Category category = constant(entry.get("category"), Category.class);
                Severity severity = constant(entry.get("severity"), Severity.class);
                if (category != null && severity != null && severity != Severity.NONE) {
                    findings.add(new Finding(
                            category, Optional.ofNullable(constant(entry.get("target"), TargetGroup.class)), severity));
                }
            }
        }
        return new Observed(verdict, findings, versions(root.get("versions")));
    }

    private static Optional<Versions> versions(@Nullable JsonNode node) {
        if (node == null
                || !node.path("lexicon").canConvertToLong()
                || !node.path("model").isString()
                || !node.path("policy").canConvertToLong()) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Versions(
                    node.get("lexicon").longValue(),
                    node.get("model").stringValue(),
                    node.get("policy").longValue()));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static <E extends Enum<E>> @Nullable E constant(@Nullable JsonNode node, Class<E> type) {
        if (node == null || !node.isString()) {
            return null;
        }
        try {
            return Enum.valueOf(type, node.stringValue());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
