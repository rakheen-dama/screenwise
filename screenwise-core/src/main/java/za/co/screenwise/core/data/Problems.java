package za.co.screenwise.core.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/** Collects the problems found in one file. */
final class Problems {

    /** Longer ids are refused before any pattern runs on them. */
    static final int MAX_ID_LENGTH = 64;

    private final String source;
    private final List<DataProblem> found = new ArrayList<>();

    Problems(String source) {
        this.source = source;
    }

    String source() {
        return source;
    }

    void add(int line, Optional<String> entryId, String message) {
        found.add(new DataProblem(source, line, entryId, message));
    }

    void wholeFile(String message) {
        add(0, Optional.empty(), message);
    }

    int count() {
        return found.size();
    }

    List<DataProblem> all() {
        return found;
    }

    /**
     * Returns {@code candidate} if it is a well-formed id under the file's own id pattern, and so
     * safe to repeat in a message. The patterns leave no room for free text, so a term typed into
     * the id column is never printed.
     */
    static Optional<String> safeId(String candidate, Pattern idPattern) {
        return candidate.length() <= MAX_ID_LENGTH
                        && idPattern.matcher(candidate).matches()
                ? Optional.of(candidate)
                : Optional.empty();
    }
}
