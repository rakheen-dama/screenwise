package za.co.screenwise.app.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class SecurityConfigurationTest {

    @Test
    void theBearerFilterGuardsTheClientApiAndNothingElse() {
        // Actuator probes and /v3/api-docs must stay reachable without a client token.
        var registration = new SecurityConfiguration().bearerTokenFilter(new ApiClientProperties(List.of()));

        assertThat(registration.getUrlPatterns()).containsExactly("/v1/*");
        assertThat(registration.getFilter()).isInstanceOf(BearerTokenFilter.class);
    }

    @Test
    void unhashedPasswordsAreRefusedOutsideTheE2eProfile() {
        var properties = new ConsoleUserProperties(
                List.of(new ConsoleUserProperties.User("reviewer", "{noop}reviewer", List.of("reviewer"))));

        assertThatIllegalStateException()
                .isThrownBy(() -> SecurityConfiguration.users(properties, environment()))
                .withMessageNotContaining("{noop}reviewer");
        assertThat(SecurityConfiguration.users(properties, environment("e2e")))
                .singleElement()
                .satisfies(user -> assertThat(user.getAuthorities())
                        .extracting(Object::toString)
                        .containsExactly("ROLE_reviewer"));
    }

    @Test
    void hashedPasswordsAreAcceptedAnywhere() {
        var properties = new ConsoleUserProperties(List.of(new ConsoleUserProperties.User(
                "editor",
                "{bcrypt}$2a$10$0123456789012345678901uHxYp8zEo5Jk5b7d1zGz8Xg4bZ2Xa",
                List.of("lexicon_editor"))));

        assertThat(SecurityConfiguration.users(properties, environment("prod"))).hasSize(1);
    }

    private static MockEnvironment environment(String... profiles) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profiles);
        return environment;
    }
}
