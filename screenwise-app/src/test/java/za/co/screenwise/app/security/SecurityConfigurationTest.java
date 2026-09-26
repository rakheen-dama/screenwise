package za.co.screenwise.app.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterProperties;
import org.springframework.mock.env.MockEnvironment;

class SecurityConfigurationTest {

    @Test
    void theClientFiltersGuardTheClientApiOnlyAfterSpringSecurityInAFixedOrder() {
        var configuration = new SecurityConfiguration();
        var limits = new ApiLimitProperties(null, null);
        var clientId = configuration.clientIdFilter();
        var rateLimit = configuration.rateLimitFilter(configuration.rateLimiter(limits));
        var size = configuration.requestSizeFilter(limits);

        // Actuator probes and /v3/api-docs must not need a client id.
        for (var registration : List.of(clientId, rateLimit, size)) {
            assertThat(registration.getUrlPatterns()).containsExactly("/v1/*");
            assertThat(registration.getOrder()).isGreaterThan(SecurityFilterProperties.DEFAULT_FILTER_ORDER);
        }
        assertThat(clientId.getOrder()).isLessThan(rateLimit.getOrder());
        assertThat(rateLimit.getOrder()).isLessThan(size.getOrder());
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

    @Test
    void weakEncodingsAreRefusedEverywhere() {
        for (String weak :
                List.of("{MD5}5f4dcc3b5aa765d61d8327deb882cf99", "{SHA-1}x", "{sha256}x", "{ldap}x", "{MD4}x")) {
            var properties = new ConsoleUserProperties(
                    List.of(new ConsoleUserProperties.User("editor", weak, List.of("lexicon_editor"))));

            assertThatIllegalStateException()
                    .as(weak)
                    .isThrownBy(() -> SecurityConfiguration.users(properties, environment("e2e")))
                    .withMessageNotContaining(weak);
        }
    }

    @Test
    void theConsolePolicyAllowsNoInlineScriptOrFraming() {
        assertThat(SecurityConfiguration.CONSOLE_CSP)
                .contains("script-src 'self';")
                .contains("frame-ancestors 'none'")
                .doesNotContain("unsafe-inline")
                .doesNotContain("unsafe-eval");
    }

    private static MockEnvironment environment(String... profiles) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profiles);
        return environment;
    }
}
