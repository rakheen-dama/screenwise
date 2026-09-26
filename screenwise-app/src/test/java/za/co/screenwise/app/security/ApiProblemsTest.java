package za.co.screenwise.app.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

/** The 401 and 403 answers, written by the entry point and the denied handler. */
class ApiProblemsTest {

    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/screen");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @Test
    void noTokenIs401WithAPlainBearerChallengeAndTheSkeletonsBody() throws Exception {
        ApiProblems.ENTRY_POINT.commence(
                request, response, new InsufficientAuthenticationException("Full authentication is required"));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("WWW-Authenticate")).isEqualTo("Bearer");
        assertThat(response.getContentType()).isEqualTo("application/problem+json");
        assertThat(response.getContentAsString())
                .isEqualTo("{\"type\":\"about:blank\",\"title\":\"Unauthorized\",\"status\":401,"
                        + "\"detail\":\"A valid bearer token is required.\"}");
    }

    @Test
    void aRejectedTokenSaysInvalidTokenButNeverWhy() throws Exception {
        ApiProblems.ENTRY_POINT.commence(
                request, response, new InvalidBearerTokenException("Jwt expired at 2026-09-26T09:00:00Z"));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("WWW-Authenticate")).isEqualTo("Bearer error=\"invalid_token\"");
        assertThat(response.getContentAsString())
                .contains("A valid bearer token is required.")
                .doesNotContain("expired");
    }

    @Test
    void aTokenWithoutTheScopeIs403NamingInsufficientScope() throws Exception {
        ApiProblems.ACCESS_DENIED.handle(request, response, new AccessDeniedException("Access Denied"));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getHeader("WWW-Authenticate")).isEqualTo("Bearer error=\"insufficient_scope\"");
        assertThat(response.getContentType()).isEqualTo("application/problem+json");
        assertThat(response.getContentAsString())
                .isEqualTo("{\"type\":\"about:blank\",\"title\":\"Forbidden\",\"status\":403,"
                        + "\"detail\":\"The token does not grant this call.\"}");
    }
}
