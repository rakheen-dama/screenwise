package za.co.screenwise.app.platform;

import org.springframework.http.HttpStatus;

/**
 * An expected failure of an API call, answered as RFC 9457 problem details by {@link
 * ProblemDetailsAdvice}. The detail is shown to the client, so it names a field or a rule, never a
 * value the client sent.
 */
public final class ApiProblem extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final HttpStatus status;

    private ApiProblem(HttpStatus status, String detail) {
        super(detail, null, false, false);
        this.status = status;
    }

    /** 400: the request is malformed or breaks a validation rule. */
    public static ApiProblem badRequest(String detail) {
        return new ApiProblem(HttpStatus.BAD_REQUEST, detail);
    }

    /** 404: nothing by that id for this client. Another client's resource is also 404, never 403. */
    public static ApiProblem notFound(String detail) {
        return new ApiProblem(HttpStatus.NOT_FOUND, detail);
    }

    /** 409: the resource exists but is not in a state that allows the call. */
    public static ApiProblem conflict(String detail) {
        return new ApiProblem(HttpStatus.CONFLICT, detail);
    }

    public HttpStatus status() {
        return status;
    }
}
