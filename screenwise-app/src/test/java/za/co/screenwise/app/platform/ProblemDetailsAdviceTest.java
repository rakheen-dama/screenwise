package za.co.screenwise.app.platform;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.Duration;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.web.context.request.ServletWebRequest;

class ProblemDetailsAdviceTest {

    private final ProblemDetailsAdvice advice = new ProblemDetailsAdvice();
    private final ServletWebRequest request = new ServletWebRequest(new MockHttpServletRequest("POST", "/v1/screen"));

    private static HttpMessageNotReadableException unreadable(Throwable cause) {
        return new HttpMessageNotReadableException(
                "JSON parse error: zzbadword", cause, new MockHttpInputMessage(new byte[0]));
    }

    /** What the advice answered: status and detail. */
    private ProblemDetail answer(Exception e) throws Exception {
        ResponseEntity<Object> answer = Objects.requireNonNull(advice.handleException(e, request));
        ProblemDetail body = (ProblemDetail) Objects.requireNonNull(answer.getBody());
        assertThat(body.getStatus()).isEqualTo(answer.getStatusCode().value());
        return body;
    }

    @Test
    void aBodyCutOffAtTheSizeCapIs413() throws Exception {
        var tooLarge = new RequestTooLargeException(8192);
        // Jackson wraps the stream's exception in its own before Spring wraps that.
        var wrapped = unreadable(new IOException("stream failed", tooLarge));

        ProblemDetail problem = answer(wrapped);

        assertThat(problem.getStatus()).isEqualTo(413);
        assertThat(problem.getDetail()).isEqualTo("The request body must be at most 8192 bytes.");
    }

    @Test
    void anyOtherUnreadableBodyIsStill400WithTheFixedDetail() throws Exception {
        ProblemDetail problem = answer(unreadable(new IOException("Unexpected character 'z'")));

        assertThat(problem.getStatus()).isEqualTo(400);
        assertThat(problem.getDetail()).isEqualTo("The request body is not valid JSON of the expected shape.");
    }

    @Test
    void aDatabaseThatIsAwayIs503WithRetryAfterAndNoDriverMessage() {
        var e = new CannotGetJdbcConnectionException("connection to zzbadword refused");

        ResponseEntity<ProblemDetail> answer = advice.dataAccess(e);

        assertThat(answer.getStatusCode().value()).isEqualTo(503);
        assertThat(answer.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("10");
        assertThat(Objects.requireNonNull(answer.getBody()).getDetail())
                .isEqualTo("The decision store is unavailable; try again later.");
    }

    @Test
    void aTransactionThatCannotStartIs503Too() {
        ResponseEntity<ProblemDetail> answer =
                advice.transaction(new CannotCreateTransactionException("no connection"));

        assertThat(answer.getStatusCode().value()).isEqualTo(503);
    }

    @Test
    void aTransactionFailureThatIsNotAnOutageIs500() {
        ResponseEntity<ProblemDetail> answer = advice.transaction(new UnexpectedRollbackException("rolled back"));

        assertThat(answer.getStatusCode().value()).isEqualTo(500);
    }

    @Test
    void anyOtherDataAccessFailureIs500WithTheFixedDetail() {
        ResponseEntity<ProblemDetail> answer =
                advice.dataAccess(new DataIntegrityViolationException("duplicate zzbadword"));

        assertThat(answer.getStatusCode().value()).isEqualTo(500);
        assertThat(Objects.requireNonNull(answer.getBody()).getDetail())
                .isEqualTo("The request could not be processed.");
    }

    @Test
    void anApiProblemWithRetryAfterCarriesTheHeaderInSeconds() {
        ResponseEntity<ProblemDetail> answer =
                advice.apiProblem(ApiProblem.serviceUnavailable("At capacity.", Duration.ofSeconds(7)));

        assertThat(answer.getStatusCode().value()).isEqualTo(503);
        assertThat(answer.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("7");
        assertThat(advice.apiProblem(ApiProblem.notFound("No.")).getHeaders().containsHeader(HttpHeaders.RETRY_AFTER))
                .isFalse();
    }
}
