package za.co.screenwise.app.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

class ApiAuthPropertiesTest {

    private static final ByteArrayResource KEY = ApiTokensTest.pem(ApiTokensTest.rsa());

    @Test
    void theIssuerAudienceAndKeyAreRequiredSoAnUnconfiguredServiceDoesNotStart() {
        assertThatThrownBy(() -> new ApiAuthProperties(null, "aud", KEY, null, null))
                .hasMessageContaining("screenwise.api.auth.issuer");
        assertThatThrownBy(() -> new ApiAuthProperties("iss", " ", KEY, null, null))
                .hasMessageContaining("screenwise.api.auth.audience");
        assertThatThrownBy(() -> new ApiAuthProperties("iss", "aud", null, null, null))
                .hasMessageContaining("screenwise.api.auth.public-key-location");
    }

    @Test
    void aKeyLocationThatDoesNotExistStopsStartUp() {
        var missing = new org.springframework.core.io.FileSystemResource("/nonexistent/public.pem");

        assertThatThrownBy(() -> new ApiAuthProperties("iss", "aud", missing, null, null))
                .hasMessageContaining("public-key-location");
    }

    @Test
    void claimNamesDefaultToRfc9068() {
        var properties = new ApiAuthProperties("iss", "aud", KEY, null, null);

        assertThat(properties.clientIdClaim()).isEqualTo("client_id");
        assertThat(properties.authoritiesClaim()).isEqualTo("scope");
    }
}
