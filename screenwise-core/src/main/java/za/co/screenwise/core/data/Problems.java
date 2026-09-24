package za.co.screenwise.core.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/** Collects the problems found in one file. */
final class Problems {

    // Ids end in a number; anything else in the id column is not repeated in a problem.
    private static final Pattern SAFE_ID = Pattern.compile("[A-Z][A-Z0-9]*(?:-[A-Za-z0-9]+)*-[0-9]+");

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

    /** Returns {@code candidate} if it is shaped like an id and so safe to repeat in a message. */
    static Optional<String> safeId(String candidate) {
        return SAFE_ID.matcher(candidate).matches() ? Optional.of(candidate) : Optional.empty();
    }
}
