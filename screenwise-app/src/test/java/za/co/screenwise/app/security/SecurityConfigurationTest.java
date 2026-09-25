package za.co.screenwise.app.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class SecurityConfigurationTest {

    @Test
    void theBearerFilterGuardsTheClientApiAndNothingElse() {
        // Actuator probes and /v3/api-docs must stay reachable without a client token.
        var registration = new SecurityConfiguration().bearerTokenFilter(new ApiClientProperties(List.of()));

        assertThat(registration.getUrlPatterns()).containsExactly("/v1/*");
        assertThat(registration.getFilter()).isInstanceOf(BearerTokenFilter.class);
    }
}
