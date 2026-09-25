package za.co.screenwise.app.security;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.ServletException;
import java.io.IOException;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class BearerTokenFilterTest {

    private static final String TOKEN_A = "test-token-client-a";
    private static final String TOKEN_B = "test-token-client-b";

    private final BearerTokenFilter filter = new BearerTokenFilter(new ApiClientProperties(List.of(
            new ApiClientProperties.Client("client-a", TOKEN_A), new ApiClientProperties.Client("client-b", TOKEN_B))));

    @Test
    void aKnownTokenPassesWithItsClientId() throws Exception {
        Outcome a = run("Bearer " + TOKEN_A);
        Outcome b = run("Bearer " + TOKEN_B);

        assertThat(a.passed()).isTrue();
        assertThat(a.request().getAttribute(ClientId.ATTRIBUTE)).isEqualTo(new ClientId("client-a"));
        assertThat(b.request().getAttribute(ClientId.ATTRIBUTE)).isEqualTo(new ClientId("client-b"));
    }

    @Test
    void theSchemeIsCaseInsensitive() throws Exception {
        assertThat(run("bearer " + TOKEN_A).passed()).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(
            strings = {
                "",
                "Bearer",
                "Bearer ",
                "Basic " + TOKEN_A,
                "Bearer test-token-client-",
                "Bearer test-token-client-aa",
                "Bearer TEST-TOKEN-CLIENT-A",
                TOKEN_A
            })
    void anythingElseIs401ProblemDetailsWithoutCallingTheChain(@Nullable String header) throws Exception {
        Outcome outcome = run(header);

        assertThat(outcome.passed()).isFalse();
        assertThat(outcome.request().getAttribute(ClientId.ATTRIBUTE)).isNull();
        MockHttpServletResponse response = outcome.response();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("WWW-Authenticate")).isEqualTo("Bearer");
        assertThat(response.getContentType()).isEqualTo("application/problem+json");
        assertThat(response.getContentAsString())
                .contains("\"status\":401")
                .contains("\"title\":\"Unauthorized\"")
                .doesNotContain("test-token");
    }

    @Test
    void withNoClientsConfiguredNothingPasses() throws Exception {
        BearerTokenFilter none = new BearerTokenFilter(new ApiClientProperties(List.of()));
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/screen");
        request.addHeader("Authorization", "Bearer " + TOKEN_A);
        MockHttpServletResponse response = new MockHttpServletResponse();

        none.doFilter(request, response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(401);
    }

    private Outcome run(@Nullable String header) throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/screen");
        if (header != null) {
            request.addHeader("Authorization", header);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        return new Outcome(request, response, chain.getRequest() != null);
    }

    private record Outcome(MockHttpServletRequest request, MockHttpServletResponse response, boolean passed) {}
}
