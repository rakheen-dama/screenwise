package za.co.screenwise.app.platform;

import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Every API error as RFC 9457 problem details. Spring's own messages can quote what the client sent
 * (a JSON parser's message quotes the input; a type mismatch quotes the value), so those are
 * replaced with fixed details, and unexpected exceptions are logged by class only: a message could
 * hold screened text.
 */
@RestControllerAdvice
class ProblemDetailsAdvice extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ProblemDetailsAdvice.class);

    /** How long a client is asked to wait when the database is away (ADR 0011). */
    static final Duration DATABASE_RETRY_AFTER = Duration.ofSeconds(10);

    @ExceptionHandler(ApiProblem.class)
    ResponseEntity<ProblemDetail> apiProblem(ApiProblem problem) {
        ResponseEntity.BodyBuilder response = ResponseEntity.status(problem.status());
        problem.retryAfter()
                .ifPresent(wait -> response.header(HttpHeaders.RETRY_AFTER, Long.toString(wait.toSeconds())));
        return response.body(ProblemDetail.forStatusAndDetail(problem.status(), problem.getMessage()));
    }

    /**
     * A database that is away is 503, never a 404 that would say a stored decision does not exist,
     * nor a 500. Any other data-access failure is unexpected.
     */
    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<ProblemDetail> dataAccess(DataAccessException e) {
        if (!DatabaseFailures.unreachable(e)) {
            return unexpected(e);
        }
        log.warn(
                "Database unavailable while handling an API call: {}",
                e.getClass().getName());
        return apiProblem(ApiProblem.serviceUnavailable(
                "The decision store is unavailable; try again later.", DATABASE_RETRY_AFTER));
    }

    @ExceptionHandler(TransactionException.class)
    ResponseEntity<ProblemDetail> transaction(TransactionException e) {
        if (!DatabaseFailures.unreachable(e)) {
            return unexpected(e);
        }
        log.warn(
                "Database unavailable while handling an API call: {}",
                e.getClass().getName());
        return apiProblem(ApiProblem.serviceUnavailable(
                "The decision store is unavailable; try again later.", DATABASE_RETRY_AFTER));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> unexpected(Exception e) {
        log.error("Unexpected {} while handling an API call", e.getClass().getName());
        log.debug("Unexpected exception", e);
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
        return ResponseEntity.status(status)
                .body(ProblemDetail.forStatusAndDetail(status, "The request could not be processed."));
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        for (Throwable cause = e.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof RequestTooLargeException tooLarge) {
                return fixed(
                        e,
                        headers,
                        HttpStatus.CONTENT_TOO_LARGE,
                        request,
                        RequestTooLargeException.detail(tooLarge.limitBytes()));
            }
        }
        return fixed(e, headers, status, request, "The request body is not valid JSON of the expected shape.");
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleTypeMismatch(
            TypeMismatchException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        String name = e.getPropertyName() == null ? "a parameter" : e.getPropertyName();
        return fixed(e, headers, status, request, name + " has the wrong format.");
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleHttpMediaTypeNotSupported(
            HttpMediaTypeNotSupportedException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        // Spring's detail quotes the Content-Type the client sent; the Accept header it adds stays.
        return fixed(e, headers, status, request, "The request body must be application/json.");
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleHttpRequestMethodNotSupported(
            HttpRequestMethodNotSupportedException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        // Spring's detail quotes the method the client sent; the Allow header it adds stays.
        return fixed(
                e, headers, status, request, "This method is not allowed here; the Allow header lists those that are.");
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleHttpMediaTypeNotAcceptable(
            HttpMediaTypeNotAcceptableException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return fixed(e, headers, status, request, "Responses are application/json; the Accept header must allow it.");
    }

    private @Nullable ResponseEntity<Object> fixed(
            Exception e, HttpHeaders headers, HttpStatusCode status, WebRequest request, String detail) {
        return handleExceptionInternal(e, ProblemDetail.forStatusAndDetail(status, detail), headers, status, request);
    }
}
