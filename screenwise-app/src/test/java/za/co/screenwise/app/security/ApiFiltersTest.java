package za.co.screenwise.app.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

/** The filters that run after Spring Security on {@code /v1}, called with a populated security context. */
class ApiFiltersTest {

    private static final long SECOND = TimeUnit.SECONDS.toNanos(1);

    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final AtomicInteger passed = new AtomicInteger();
    private final AtomicLong now = new AtomicLong(1_000 * SECOND);

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private static void signedIn(Authentication authentication) {
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    private static Authentication client(String name) {
        var token = new TestingAuthenticationToken(name, null, "SCOPE_screenwise.screen");
        token.setAuthenticated(true);
        return token;
    }

    @Test
    void theClientIdFromTheTokenBecomesTheRequestAttribute() throws Exception {
        signedIn(client("client-a"));
        var request = new MockHttpServletRequest("POST", "/v1/screen");

        new ClientIdFilter().doFilter(request, response, (req, res) -> passed.incrementAndGet());

        assertThat(passed).hasValue(1);
        assertThat(request.getAttribute(ClientId.ATTRIBUTE)).isEqualTo(new ClientId("client-a"));
    }

    @Test
    void withoutAnAuthenticatedClientTheFilterFailsClosedWith401() throws Exception {
        signedIn(new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
        var request = new MockHttpServletRequest("POST", "/v1/screen");

        new ClientIdFilter().doFilter(request, response, (req, res) -> passed.incrementAndGet());

        assertThat(passed).hasValue(0);
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(request.getAttribute(ClientId.ATTRIBUTE)).isNull();
    }

    @Test
    void noSecurityContextAtAllIs401Too() throws Exception {
        var request = new MockHttpServletRequest("GET", "/v1/decisions/x");

        new ClientIdFilter().doFilter(request, response, (req, res) -> passed.incrementAndGet());

        assertThat(passed).hasValue(0);
        assertThat(response.getStatus()).isEqualTo(401);
    }

    private RateLimitFilter rateLimit(int screen, int deepReview) {
        var limits = new ApiLimitProperties.RateLimits(
                new TokenBucket.Limit(screen, 1),
                new TokenBucket.Limit(deepReview, 1),
                new TokenBucket.Limit(1, 1),
                Map.of());
        return new RateLimitFilter(new RateLimiter(limits, now::get, 100));
    }

    private MockHttpServletResponse call(RateLimitFilter filter, String method, String path, String client)
            throws Exception {
        var request = new MockHttpServletRequest(method, path);
        request.setAttribute(ClientId.ATTRIBUTE, new ClientId(client));
        var answer = new MockHttpServletResponse();
        filter.doFilter(request, answer, (req, res) -> passed.incrementAndGet());
        return answer;
    }

    @Test
    void overTheScreenLimitIs429WithRetryAfterAndProblemDetails() throws Exception {
        var filter = rateLimit(1, 5);
        call(filter, "POST", "/v1/screen", "client-a");

        var refused = call(filter, "POST", "/v1/screen", "client-a");

        assertThat(passed).hasValue(1);
        assertThat(refused.getStatus()).isEqualTo(429);
        assertThat(refused.getHeader("Retry-After")).isEqualTo("1");
        assertThat(refused.getContentType()).isEqualTo("application/problem+json");
        assertThat(refused.getContentAsString())
                .isEqualTo("{\"type\":\"about:blank\",\"title\":\"Too Many Requests\",\"status\":429,"
                        + "\"detail\":\"Rate limit reached; retry after the Retry-After interval.\"}");
    }

    @Test
    void theLimitRecoversAsTheBucketRefills() throws Exception {
        var filter = rateLimit(1, 5);
        call(filter, "POST", "/v1/screen", "client-a");
        now.addAndGet(SECOND);

        assertThat(call(filter, "POST", "/v1/screen", "client-a").getStatus()).isEqualTo(200);
        assertThat(passed).hasValue(2);
    }

    @Test
    void deepReviewHasItsOwnLimit() throws Exception {
        var filter = rateLimit(5, 1);
        String path = "/v1/decisions/0199a7c2-5b1e-7c3a-9f10-2d4e6a8b0c12/deep-review";
        call(filter, "POST", path, "client-a");

        assertThat(call(filter, "POST", path, "client-a").getStatus()).isEqualTo(429);
        assertThat(call(filter, "POST", "/v1/screen", "client-a").getStatus()).isEqualTo(200);
    }

    @Test
    void appealsHaveTheirOwnLimit() throws Exception {
        var filter = rateLimit(5, 5);
        String path = "/v1/decisions/0199a7c2-5b1e-7c3a-9f10-2d4e6a8b0c12/appeal";
        call(filter, "POST", path, "client-a");

        assertThat(call(filter, "POST", path, "client-a").getStatus()).isEqualTo(429);
        assertThat(call(filter, "POST", path, "client-b").getStatus()).isEqualTo(200);
        assertThat(call(filter, "POST", "/v1/screen", "client-a").getStatus()).isEqualTo(200);
    }

    @Test
    void aLimitedCallWithoutAClientIdIsRefusedNotLetThroughUnmetered() throws Exception {
        var request = new MockHttpServletRequest("POST", "/v1/screen");

        rateLimit(1, 1).doFilter(request, response, (req, res) -> passed.incrementAndGet());

        assertThat(passed).hasValue(0);
        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void readsAreNotRateLimited() throws Exception {
        var filter = rateLimit(1, 1);
        for (int i = 0; i < 5; i++) {
            call(filter, "GET", "/v1/decisions/0199a7c2-5b1e-7c3a-9f10-2d4e6a8b0c12", "client-a");
        }

        assertThat(passed).hasValue(5);
    }
}
