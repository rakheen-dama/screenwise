package za.co.screenwise.app.platform;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The OpenAPI document springdoc serves at {@code /v3/api-docs}, generated from the controllers.
 * Examples in it are synthetic. T-033 commits a reviewed copy and checks it against this one.
 */
@Configuration(proxyBeanMethods = false)
class OpenApiConfiguration {

    private static final String BEARER = "bearer";

    /** How callers authenticate and what limits apply (docs/design/03-api.md, ADR 0010). */
    static final String TOKENS = "An OAuth2 client-credentials access token (JWT) from the configured issuer."
            + " Scopes: screenwise.screen for POST /v1/screen and deep review, screenwise.read for"
            + " GET /v1/decisions/{id} and /v1/taxonomy, screenwise.appeal for appeals. A missing or"
            + " rejected token is 401; a token without the call's scope is 403. Screening and deep"
            + " review are rate limited per client (429 with Retry-After), and a request body over the"
            + " size cap is 413.";

    @Bean
    OpenAPI screenwiseOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Screenwise API")
                        .version("v1")
                        .description("Screens short user text for profanity, hate speech and restricted names. "
                                + "Responses carry reason codes, never the input or what matched."))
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
}
