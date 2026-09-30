package za.co.screenwise.app.platform;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The OpenAPI document springdoc serves at {@code /v3/api-docs}, generated from the controllers.
 * Examples in it are synthetic. {@code docs/api/openapi.yaml} is the reviewed copy, and
 * {@code e2e/tests/api/openapi.spec.ts} fails when the served document drifts from it.
 */
@Configuration(proxyBeanMethods = false)
class OpenApiConfiguration {

    private static final String BEARER = "bearer";
    static final String PROBLEM = "Problem";
    private static final String PROBLEM_JSON = "application/problem+json";

    /** How callers authenticate and what limits apply (docs/design/03-api.md, ADR 0010). */
    static final String TOKENS = "An OAuth2 client-credentials access token (JWT) from the configured issuer."
            + " Scopes: screenwise.screen for POST /v1/screen and deep review, screenwise.read for"
            + " GET /v1/decisions/{id} and /v1/taxonomy, screenwise.appeal for appeals. A missing or"
            + " rejected token is 401; a token without the call's scope is 403. Screening and deep"
            + " review are rate limited per client (429 with Retry-After), and a request body over the"
            + " size cap is 413.";

    static final String DESCRIPTION = "Screens short user text for profanity, hate speech and restricted names."
            + " Responses carry reason codes, never the input or what matched. Errors are RFC 9457 problem"
            + " details whose detail names the field or rule, never the value sent. Another method on one of"
            + " these paths is 405 with an Allow header.";

    /** An error answer: its status, the component it is published as, and what it means. */
    record ErrorResponse(int status, String name, String description, List<String> headers) {}

    private static final String RETRY_AFTER = "Retry-After";
    private static final String WWW_AUTHENTICATE = "WWW-Authenticate";

    static final List<ErrorResponse> ERROR_RESPONSES = List.of(
            new ErrorResponse(
                    400,
                    "BadRequest",
                    "The request breaks a validation rule; detail names the field and the rule, never the value.",
                    List.of()),
            new ErrorResponse(
                    401,
                    "Unauthorized",
                    "No valid bearer token. The challenge is Bearer, or Bearer error=\"invalid_token\" when a token"
                            + " was presented and rejected, never saying why.",
                    List.of(WWW_AUTHENTICATE)),
            new ErrorResponse(
                    403,
                    "Forbidden",
                    "The token lacks the call's scope (Bearer error=\"insufficient_scope\").",
                    List.of(WWW_AUTHENTICATE)),
            new ErrorResponse(
                    404,
                    "NotFound",
                    "No decision with that id for this client, whether or not another has one.",
                    List.of()),
            new ErrorResponse(406, "NotAcceptable", "The Accept header does not allow application/json.", List.of()),
            new ErrorResponse(
                    409,
                    "Conflict",
                    "The decision is not in a state that allows the call: only a REVIEW decision can be"
                            + " deep-reviewed, and a decision past its retention period can be neither deep-reviewed"
                            + " nor appealed.",
                    List.of()),
            new ErrorResponse(413, "ContentTooLarge", "The request body is over the cap (8 KB).", List.of()),
            new ErrorResponse(415, "UnsupportedMediaType", "The request body is not application/json.", List.of()),
            new ErrorResponse(
                    429,
                    "TooManyRequests",
                    "Over the client's rate limit; Retry-After says how many seconds to wait.",
                    List.of(RETRY_AFTER)),
            new ErrorResponse(
                    503,
                    "ServiceUnavailable",
                    "The decision store cannot take or answer the call; Retry-After says how many seconds to wait.",
                    List.of(RETRY_AFTER)));

    /**
     * The error answers each client call can give, by method and path (docs/design/03-api.md, Errors).
     * A new call must be added here: the document is not served without its errors.
     */
    static final Map<String, List<Integer>> ERRORS = Map.of(
            "POST /v1/screen", List.of(400, 401, 403, 406, 413, 415, 429, 503),
            "POST /v1/decisions/{id}/deep-review", List.of(400, 401, 403, 404, 406, 409, 429, 503),
            "GET /v1/decisions/{id}", List.of(400, 401, 403, 404, 406, 503),
            "POST /v1/decisions/{id}/appeal", List.of(400, 401, 403, 404, 406, 409, 413, 415, 503),
            "GET /v1/taxonomy", List.of(401, 403, 406));

    /** Calls that answer with an ETag and 304 when {@code If-None-Match} names it. */
    static final Set<String> REVALIDATED = Set.of("GET /v1/taxonomy");

    private static final ApiResponse NOT_MODIFIED = new ApiResponse()
            .description("If-None-Match names the current ETag: the client's copy is current. No body.");

    @Bean
    OpenAPI screenwiseOpenApi() {
        return new OpenAPI()
                .info(new Info().title("Screenwise API").version("v1").description(DESCRIPTION))
                // Relative, so the document names no host and reads the same wherever it is served.
                .servers(List.of(new Server().url("/")))
                .components(new Components()
                        .addSecuritySchemes(
                                BEARER,
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")
                                        .description(TOKENS)))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }

    @Bean
    OpenApiCustomizer problemResponses() {
        return OpenApiConfiguration::addProblemResponses;
    }

    /**
     * Adds the problem-details schema and error responses, and gives every operation its errors from
     * {@link #ERRORS}. springdoc cannot derive them: the handlers in {@link ProblemDetailsAdvice}
     * choose their status at run time.
     *
     * @throws IllegalStateException if an operation has no entry in {@link #ERRORS}
     */
    static void addProblemResponses(OpenAPI api) {
        Components components = api.getComponents();
        components.addSchemas(PROBLEM, problemSchema());
        for (ErrorResponse error : ERROR_RESPONSES) {
            components.addResponses(error.name(), response(error));
        }
        api.getPaths()
                .forEach((path, item) -> item.readOperationsMap().forEach((method, operation) -> {
                    List<Integer> statuses = ERRORS.get(method.name() + " " + path);
                    if (statuses == null) {
                        throw new IllegalStateException(
                                "No error responses for " + method + " " + path + " in OpenApiConfiguration.ERRORS");
                    }
                    for (int status : statuses) {
                        operation
                                .getResponses()
                                .addApiResponse(
                                        String.valueOf(status),
                                        new ApiResponse().$ref("#/components/responses/" + nameOf(status)));
                    }
                    if (REVALIDATED.contains(method.name() + " " + path)) {
                        operation.getResponses().addApiResponse("304", NOT_MODIFIED);
                    }
                }));
    }

    private static String nameOf(int status) {
        return ERROR_RESPONSES.stream()
                .filter(error -> error.status() == status)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No error response for status " + status))
                .name();
    }

    private static ApiResponse response(ErrorResponse error) {
        ApiResponse response = new ApiResponse()
                .description(error.description())
                .content(new Content()
                        .addMediaType(
                                PROBLEM_JSON,
                                new MediaType().schema(new Schema<>().$ref("#/components/schemas/" + PROBLEM))));
        for (String header : error.headers()) {
            response.addHeaderObject(
                    header,
                    header.equals(RETRY_AFTER)
                            ? new Header().description("Seconds to wait.").schema(new IntegerSchema())
                            : new Header().description("The bearer challenge.").schema(new StringSchema()));
        }
        return response;
    }

    private static ObjectSchema problemSchema() {
        ObjectSchema problem = new ObjectSchema();
        problem.setDescription("RFC 9457 problem details. Never contains the value sent or the screened text.");
        problem.addProperty("type", new StringSchema().example("about:blank"));
        problem.addProperty("title", new StringSchema().example("Bad Request"));
        problem.addProperty("status", new IntegerSchema().example(400));
        problem.addProperty("detail", new StringSchema().example("text must not be blank."));
        problem.addProperty("instance", new StringSchema().example("/v1/screen"));
        return problem;
    }
}
