package za.co.screenwise.app.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.ServletRequest;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.DelegatingServletInputStream;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.util.unit.DataSize;
import za.co.screenwise.app.platform.RequestTooLargeException;

class RequestSizeFilterTest {

    private static final int CAP = 16;

    private final RequestSizeFilter filter = new RequestSizeFilter(DataSize.ofBytes(CAP));
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final AtomicReference<ServletRequest> passed = new AtomicReference<>();

    private void run(MockHttpServletRequest request) throws Exception {
        filter.doFilter(request, response, (req, res) -> passed.set(req));
    }

    private static MockHttpServletRequest withBody(byte[] body) {
        var request = new MockHttpServletRequest("POST", "/v1/screen");
        request.setContent(body);
        return request;
    }

    /** A body sent chunked: no Content-Length, so only reading it can tell its size. */
    private static MockHttpServletRequest chunked(byte[] body) {
        var request = new MockHttpServletRequest("POST", "/v1/screen") {
            @Override
            public jakarta.servlet.ServletInputStream getInputStream() {
                return new DelegatingServletInputStream(new ByteArrayInputStream(body));
            }
        };
        request.addHeader("Transfer-Encoding", "chunked");
        return request;
    }

    @Test
    void aDeclaredLengthOverTheCapIs413WithoutReadingTheBody() throws Exception {
        run(withBody(new byte[CAP + 1]));

        assertThat(passed.get()).isNull();
        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(response.getContentType()).isEqualTo("application/problem+json");
        assertThat(response.getContentAsString())
                .isEqualTo("{\"type\":\"about:blank\",\"title\":\"Content Too Large\",\"status\":413,"
                        + "\"detail\":\"The request body must be at most 16 bytes.\"}");
    }

    @Test
    void aBodyAtTheCapPassesThroughUnchanged() throws Exception {
        byte[] body = "0123456789abcdef".getBytes(StandardCharsets.US_ASCII);

        run(withBody(body));

        assertThat(passed.get().getInputStream().readAllBytes()).isEqualTo(body);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void aChunkedBodyPastTheCapFailsWhileBeingRead() throws Exception {
        run(chunked(new byte[CAP + 1]));

        var in = passed.get().getInputStream();
        assertThatThrownBy(in::readAllBytes).isInstanceOf(RequestTooLargeException.class);
    }

    @Test
    void aChunkedBodyPastTheCapFailsByteByByteToo() throws Exception {
        run(chunked(new byte[CAP + 1]));

        var in = passed.get().getInputStream();
        for (int i = 0; i < CAP; i++) {
            assertThat(in.read()).isZero();
        }
        assertThatThrownBy(in::read).isInstanceOf(RequestTooLargeException.class);
    }

    @Test
    void aChunkedBodyWithinTheCapIsReadWhole() throws Exception {
        byte[] body = "{\"a\":1}".getBytes(StandardCharsets.US_ASCII);

        run(chunked(body));

        assertThat(passed.get().getInputStream().readAllBytes()).isEqualTo(body);
    }
}
