package za.co.screenwise.app.platform;

import java.io.IOException;

/**
 * A request body grew past the size cap while it was being read (a body sent without a {@code
 * Content-Length}). An {@link IOException}, so it travels out of the JSON parser like any read
 * failure; {@link ProblemDetailsAdvice} finds it among the causes and answers 413.
 */
public final class RequestTooLargeException extends IOException {

    private static final long serialVersionUID = 1L;

    private final long limitBytes;

    public RequestTooLargeException(long limitBytes) {
        super("request body over " + limitBytes + " bytes");
        this.limitBytes = limitBytes;
    }

    /** The cap the body passed. */
    public long limitBytes() {
        return limitBytes;
    }

    /** The detail every 413 carries, from the filter or from the advice. */
    public static String detail(long limitBytes) {
        return "The request body must be at most " + limitBytes + " bytes.";
    }
}
