package za.co.screenwise.app.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

class ApiAccessTest {

    private final ApiAccess access = new ApiAccess();

    private static Authentication client(String... scopes) {
        List<String> authorities =
                Arrays.stream(scopes).map(scope -> "SCOPE_" + scope).toList();
        var token = new TestingAuthenticationToken("client-a", null, authorities.toArray(String[]::new));
        token.setAuthenticated(true);
        return token;
    }

    private static Authentication anonymous() {
        return new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));
    }

    private boolean allows(String method, String path, @Nullable Authentication who) {
        var request = new MockHttpServletRequest(method, path);
        return access.authorize(() -> who, new RequestAuthorizationContext(request))
                .isGranted();
    }

    @ParameterizedTest(name = "{0} {1} needs {2}")
    @CsvSource({
        "POST, /v1/screen, screenwise.screen",
        "POST, /v1/decisions/0199a7c2-5b1e-7c3a-9f10-2d4e6a8b0c12/deep-review, screenwise.screen",
        "GET, /v1/decisions/0199a7c2-5b1e-7c3a-9f10-2d4e6a8b0c12, screenwise.read",
        "GET, /v1/taxonomy, screenwise.read",
        "POST, /v1/decisions/0199a7c2-5b1e-7c3a-9f10-2d4e6a8b0c12/appeal, screenwise.appeal",
        "GET, /actuator/info, screenwise.ops",
        "GET, /actuator/prometheus, screenwise.ops",
        "GET, /actuator/health, screenwise.ops",
        "GET, /actuator/health/db-extensions, screenwise.ops",
        "GET, /actuator/env, screenwise.ops",
        "POST, /actuator/shutdown, screenwise.ops",
    })
    void eachRouteNeedsItsScopeAndNoOther(String method, String path, String scope) {
        assertThat(allows(method, path, client(scope))).isTrue();
        assertThat(allows(method, path, client("screenwise.other"))).isFalse();
        assertThat(allows(method, path, client())).isFalse();
        assertThat(allows(method, path, anonymous())).isFalse();
        assertThat(allows(method, path, null)).isFalse();
    }

    @ParameterizedTest(name = "{0} {1} is open")
    @CsvSource({
        "GET, /actuator/health/liveness",
        "GET, /actuator/health/readiness",
        "GET, /v3/api-docs",
        "GET, /v3/api-docs/swagger-config",
        "GET, /v3/api-docs.yaml",
    })
    void probesAndTheApiDocumentAreOpen(String method, String path) {
        assertThat(allows(method, path, anonymous())).isTrue();
        assertThat(allows(method, path, null)).isTrue();
    }

    @ParameterizedTest(name = "{0} {1} reaches the application for any client, which answers 405")
    @CsvSource({
        "GET, /v1/screen",
        "HEAD, /v1/screen",
        "PUT, /v1/screen",
        "DELETE, /v1/decisions/0199a7c2-5b1e-7c3a-9f10-2d4e6a8b0c12",
        "POST, /v1/decisions/0199a7c2-5b1e-7c3a-9f10-2d4e6a8b0c12",
        "GET, /v1/decisions/0199a7c2-5b1e-7c3a-9f10-2d4e6a8b0c12/deep-review",
        "GET, /v1/decisions/0199a7c2-5b1e-7c3a-9f10-2d4e6a8b0c12/appeal",
        "POST, /v1/taxonomy",
    })
    void anotherMethodOnAClientApiPathNeedsATokenButNoScope(String method, String path) {
        assertThat(allows(method, path, client())).isTrue();
        assertThat(allows(method, path, client("screenwise.other"))).isTrue();
        assertThat(allows(method, path, anonymous())).isFalse();
        assertThat(allows(method, path, null)).isFalse();
    }

    @ParameterizedTest(name = "HEAD {0} needs {1}, as GET does")
    @CsvSource({
        "/v1/decisions/0199a7c2-5b1e-7c3a-9f10-2d4e6a8b0c12, screenwise.read",
        "/v1/taxonomy, screenwise.read",
        "/actuator/health/liveness, ",
    })
    void headIsJudgedAsGetBecauseSpringServesItThroughTheGetHandler(String path, @Nullable String scope) {
        if (scope == null) {
            assertThat(allows("HEAD", path, null)).isTrue();
            return;
        }
        assertThat(allows("HEAD", path, client(scope))).isTrue();
        assertThat(allows("HEAD", path, client("screenwise.screen"))).isFalse();
        assertThat(allows("HEAD", path, client())).isFalse();
    }

    @ParameterizedTest(name = "{0} {1} is denied")
    @CsvSource({
        // Paths nobody named.
        "GET, /v1/unknown",
        "POST, /v1/decisions/a/b/deep-review",
        "GET, /v2/screen",
    })
    void anythingTheTableDoesNotNameIsDeniedWhateverTheScopes(String method, String path) {
        Authentication everything =
                client("screenwise.screen", "screenwise.read", "screenwise.appeal", "screenwise.ops");

        assertThat(allows(method, path, everything)).isFalse();
    }

    @org.junit.jupiter.api.Test
    void anEncodedPathIsJudgedAsTheRouteItReaches() {
        assertThat(allows("POST", "/v1/%73creen", client("screenwise.screen"))).isTrue();
        assertThat(allows("POST", "/v1/%73creen", client("screenwise.read"))).isFalse();
    }

    @org.junit.jupiter.api.Test
    void aDoubledSlashMatchesNoRoute() {
        assertThat(allows("POST", "/v1//screen", client("screenwise.screen"))).isFalse();
    }
}
