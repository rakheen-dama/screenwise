package za.co.screenwise.core.data;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Thrown when data the engine was asked to load breaks a rule. The message lists every problem by
 * file, line, id and rule; it never contains a field value.
 */
public final class DataValidationException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    @SuppressWarnings("serial") // an immutable List.copyOf of records; this exception is never serialised
    private final List<DataProblem> problems;

    public DataValidationException(List<DataProblem> problems) {
        super(describe(problems));
        this.problems = List.copyOf(problems);
    }

    public List<DataProblem> problems() {
        return problems;
    }

    private static String describe(List<DataProblem> problems) {
        return problems.size() + " data problem(s):\n"
                + problems.stream().map(DataProblem::toString).collect(Collectors.joining("\n"));
    }
}
