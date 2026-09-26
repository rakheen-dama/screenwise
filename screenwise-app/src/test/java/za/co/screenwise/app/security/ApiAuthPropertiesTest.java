package za.co.screenwise.app.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;

class ApiAuthPropertiesTest {

    private static final ByteArrayResource KEY = ApiTokensTest.pem(ApiTokensTest.rsa());
    private static final URI JWKS = URI.create("http://localhost:8180/realms/screenwise/protocol/openid-connect/certs");

    @Test
    void theIssuerAndAudienceAreRequiredSoAnUnconfiguredServiceDoesNotStart() {
        assertThatThrownBy(() -> new ApiAuthProperties(null, "aud", null, JWKS, null, null))
                .hasMessageContaining("screenwise.api.auth.issuer");
        assertThatThrownBy(() -> new ApiAuthProperties("iss", " ", null, JWKS, null, null))
                .hasMessageContaining("screenwise.api.auth.audience");
    }

    @Test
    void exactlyOneKeySourceIsRequired() {
        assertThatThrownBy(() -> new ApiAuthProperties("iss", "aud", null, null, null, null))
                .hasMessageContaining("jwk-set-uri")
                .hasMessageContaining("public-key-location");
        assertThatThrownBy(() -> new ApiAuthProperties("iss", "aud", KEY, JWKS, null, null))
                .hasMessageContaining("not both");
    }

    @Test
    void aKeyLocationThatDoesNotExistStopsStartUp() {
        var missing = new FileSystemResource("/nonexistent/public.pem");

        assertThatThrownBy(() -> new ApiAuthProperties("iss", "aud", missing, null, null, null))
                .hasMessageContaining("public-key-location");
    }

    @Test
    void aKeySetUriMustBeHttp() {
        assertThatThrownBy(() -> new ApiAuthProperties("iss", "aud", null, URI.create("file:/etc/keys"), null, null))
                .hasMessageContaining("jwk-set-uri");
    }

    @Test
    void claimNamesDefaultToRfc9068() {
        var properties = new ApiAuthProperties("iss", "aud", null, JWKS, null, null);

        assertThat(properties.clientIdClaim()).isEqualTo("client_id");
        assertThat(properties.authoritiesClaim()).isEqualTo("scope");
    }
}
