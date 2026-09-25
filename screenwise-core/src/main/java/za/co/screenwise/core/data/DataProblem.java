package za.co.screenwise.core.data;

import java.util.Objects;
import java.util.Optional;

/**
 * One thing wrong with a data file.
 *
 * <p>Never holds a field value: the message names the column and the rule, and the entry id is
 * present only when the row's id is well formed.
 *
 * @param source the file, as named by the caller (a path relative to {@code data/} in practice)
 * @param line 1-based physical line the row starts on, or 0 when the problem concerns the whole file
 * @param entryId the row's id, when it has a well-formed one
 * @param message what is wrong
 */
public record DataProblem(String source, int line, Optional<String> entryId, String message) {

    public DataProblem {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(entryId, "entryId");
        Objects.requireNonNull(message, "message");
        if (line < 0) {
            throw new IllegalArgumentException("line must not be negative");
        }
    }

    /** {@code source:line: [id] message}, leaving out the parts that are absent. */
    @Override
    public String toString() {
        StringBuilder text = new StringBuilder(source);
        if (line > 0) {
            text.append(':').append(line);
        }
        text.append(": ");
        entryId.ifPresent(id -> text.append('[').append(id).append("] "));
        return text.append(message).toString();
    }
}
