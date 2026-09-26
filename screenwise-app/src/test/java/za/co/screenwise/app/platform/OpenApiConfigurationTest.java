package za.co.screenwise.app.platform;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityScheme;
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
}
