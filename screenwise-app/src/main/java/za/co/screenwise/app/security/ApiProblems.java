package za.co.screenwise.app.security;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * The client API's 401 and 403 answers: fixed problem-details bodies and RFC 6750 challenges. The
 * challenge says {@code invalid_token} when a token was presented and rejected, so a client knows to
 * fetch a new one, but never why: decoder messages would help an attacker tune a forged token.
 */
final class ApiProblems {

    private ApiProblems() {}

    private static final String UNAUTHORIZED = """
            {"type":"about:blank","title":"Unauthorized","status":401,\
            "detail":"A valid bearer token is required."}""";

    private static final String FORBIDDEN = """
            {"type":"about:blank","title":"Forbidden","status":403,\
            "detail":"The token does not grant this call."}""";

    static final AuthenticationEntryPoint ENTRY_POINT = (request, response, failure) -> write(
            response,
            HttpServletResponse.SC_UNAUTHORIZED,
            failure instanceof OAuth2AuthenticationException ? "Bearer error=\"invalid_token\"" : "Bearer",
            UNAUTHORIZED);

    static final AccessDeniedHandler ACCESS_DENIED = (request, response, denied) ->
            write(response, HttpServletResponse.SC_FORBIDDEN, "Bearer error=\"insufficient_scope\"", FORBIDDEN);

    private static void write(HttpServletResponse response, int status, String challenge, String body)
            throws IOException {
        response.setStatus(status);
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, challenge);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
    }
}
