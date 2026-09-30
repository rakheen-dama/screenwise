package za.co.screenwise.app.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.server.PathContainer;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * Applies the per-client rate limits to screening, deep review and appeals, after {@link ClientIdFilter} has
 * named the client. Calls the security chain refused never get here, so they take no tokens; a
 * call that is later a 400 does, which is what makes probing cost something.
 */
final class RateLimitFilter extends OncePerRequestFilter {

    private static final PathPattern SCREEN = PathPatternParser.defaultInstance.parse("/v1/screen");
    private static final PathPattern DEEP_REVIEW =
            PathPatternParser.defaultInstance.parse("/v1/decisions/{id}/deep-review");
    private static final PathPattern APPEAL = PathPatternParser.defaultInstance.parse("/v1/decisions/{id}/appeal");
    private static final String TOO_MANY = """
            {"type":"about:blank","title":"Too Many Requests","status":429,\
            "detail":"Rate limit reached; retry after the Retry-After interval."}""";

    private final RateLimiter limiter;

    RateLimitFilter(RateLimiter limiter) {
        this.limiter = limiter;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        RateLimiter.Kind kind = kind(request);
        if (kind != null) {
            if (!(request.getAttribute(ClientId.ATTRIBUTE) instanceof ClientId client)) {
                // Registered before ClientIdFilter by mistake: refuse rather than stop limiting.
                ApiProblems.ENTRY_POINT.commence(
                        request, response, new InsufficientAuthenticationException("no client id to limit"));
                return;
            }
            long wait = limiter.take(client, kind);
            if (wait > 0) {
                response.setStatus(429);
                response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(TokenBucket.retryAfterSeconds(wait)));
                response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
                response.getOutputStream().write(TOO_MANY.getBytes(StandardCharsets.UTF_8));
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private static RateLimiter.@Nullable Kind kind(HttpServletRequest request) {
        if (!HttpMethod.POST.matches(request.getMethod())) {
            return null;
        }
        PathContainer path = PathContainer.parsePath(
                request.getRequestURI().substring(request.getContextPath().length()));
        if (SCREEN.matches(path)) {
            return RateLimiter.Kind.SCREEN;
        }
        if (DEEP_REVIEW.matches(path)) {
            return RateLimiter.Kind.DEEP_REVIEW;
        }
        if (APPEAL.matches(path)) {
            return RateLimiter.Kind.APPEAL;
        }
        return null;
    }
}
