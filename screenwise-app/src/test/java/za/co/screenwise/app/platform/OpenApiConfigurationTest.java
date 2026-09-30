package za.co.screenwise.app.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;

class OpenApiConfigurationTest {

    @Test
    void theDocumentDeclaresBearerAuthForEveryOperation() {
        OpenAPI api = new OpenApiConfiguration().screenwiseOpenApi();

        assertThat(api.getInfo().getVersion()).isEqualTo("v1");
        assertThat(api.getComponents().getSecuritySchemes()).hasEntrySatisfying("bearer", bearer -> {
            assertThat(bearer.getType()).isEqualTo(SecurityScheme.Type.HTTP);
            assertThat(bearer.getScheme()).isEqualTo("bearer");
            assertThat(bearer.getBearerFormat()).isEqualTo("JWT");
            assertThat(bearer.getDescription())
                    .contains("screenwise.screen", "screenwise.read", "screenwise.appeal")
                    .contains("429")
                    .contains("413");
        });
        assertThat(api.getSecurity())
                .singleElement()
                .satisfies(requirement -> assertThat(requirement).containsKey("bearer"));
    }

    private static OpenAPI withPaths(String... methodAndPaths) {
        OpenAPI api = new OpenApiConfiguration().screenwiseOpenApi().paths(new Paths());
        for (String methodAndPath : methodAndPaths) {
            String[] parts = methodAndPath.split(" ", 2);
            PathItem item = api.getPaths().computeIfAbsent(parts[1], path -> new PathItem());
            item.operation(
                    PathItem.HttpMethod.valueOf(parts[0]),
                    new Operation().responses(new ApiResponses().addApiResponse("200", new ApiResponse())));
        }
        return api;
    }

    private static ApiResponses responses(OpenAPI api, String method, String path) {
        PathItem item = Objects.requireNonNull(api.getPaths().get(path), path);
        Operation operation = Objects.requireNonNull(
                item.readOperationsMap().get(PathItem.HttpMethod.valueOf(method)), method + " " + path);
        return operation.getResponses();
    }

    private static ApiResponse component(OpenAPI api, String name) {
        return Objects.requireNonNull(api.getComponents().getResponses().get(name), name);
    }

    @Test
    void everyCallGetsItsDocumentedErrorsAsProblemDetailsBesideItsAnswer() {
        OpenAPI api = withPaths(
                "POST /v1/screen",
                "POST /v1/decisions/{id}/deep-review",
                "GET /v1/decisions/{id}",
                "POST /v1/decisions/{id}/appeal",
                "GET /v1/taxonomy");

        OpenApiConfiguration.addProblemResponses(api);

        assertThat(responses(api, "POST", "/v1/screen"))
                .containsOnlyKeys("200", "400", "401", "403", "406", "413", "415", "429", "503")
                .hasEntrySatisfying(
                        "429",
                        response -> assertThat(response.get$ref()).isEqualTo("#/components/responses/TooManyRequests"));
        assertThat(responses(api, "POST", "/v1/decisions/{id}/deep-review"))
                .containsOnlyKeys("200", "400", "401", "403", "404", "406", "409", "429", "503");
        assertThat(responses(api, "GET", "/v1/decisions/{id}"))
                .containsOnlyKeys("200", "400", "401", "403", "404", "406", "503");
        assertThat(responses(api, "POST", "/v1/decisions/{id}/appeal"))
                .containsOnlyKeys("200", "400", "401", "403", "404", "406", "409", "413", "415", "429", "503");
        assertThat(responses(api, "GET", "/v1/taxonomy"))
                .containsOnlyKeys("200", "304", "401", "403", "406")
                .hasEntrySatisfying("304", response -> {
                    assertThat(response.getDescription()).contains("If-None-Match");
                    assertThat(response.getContent()).isNull();
                });
    }

    @Test
    void errorResponsesAreProblemJsonAndThoseThatAskForPatienceSayHowLong() {
        OpenAPI api = withPaths("POST /v1/screen");

        OpenApiConfiguration.addProblemResponses(api);

        assertThat(api.getComponents().getSchemas()).containsKey(OpenApiConfiguration.PROBLEM);
        assertThat(api.getComponents().getResponses())
                .hasSize(OpenApiConfiguration.ERROR_RESPONSES.size())
                .allSatisfy((name, response) ->
                        assertThat(response.getContent()).containsOnlyKeys("application/problem+json"));
        assertThat(component(api, "ServiceUnavailable").getHeaders()).containsOnlyKeys("Retry-After");
        assertThat(component(api, "Unauthorized").getHeaders()).containsOnlyKeys("WWW-Authenticate");
    }

    @Test
    void everyDocumentedStatusHasAnErrorResponse() {
        assertThat(OpenApiConfiguration.ERRORS.values().stream().flatMap(List::stream))
                .allSatisfy(status -> assertThat(OpenApiConfiguration.ERROR_RESPONSES)
                        .anySatisfy(error -> assertThat(error.status()).isEqualTo(status)));
    }

    @Test
    void aCallWithoutDocumentedErrorsStopsTheDocument() {
        OpenAPI api = withPaths("GET /v1/unlisted");

        assertThatThrownBy(() -> OpenApiConfiguration.addProblemResponses(api))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GET /v1/unlisted");
    }

    @Test
    void theDocumentNamesNoHost() {
        assertThat(new OpenApiConfiguration().screenwiseOpenApi().getServers())
                .singleElement()
                .satisfies(server -> assertThat(server.getUrl()).isEqualTo("/"));
    }
}
