package za.co.screenwise.core.data;

import java.util.List;

/**
 * What a loader found in one file: the rows that passed every rule, and every problem. A row with
 * a problem is left out of {@code entries}.
 *
 * @param entries valid rows in file order, of every status
 * @param problems problems in file order; empty when the file is valid
 */
public record ParseResult<T>(List<T> entries, List<DataProblem> problems) {

    public ParseResult {
        entries = List.copyOf(entries);
        problems = List.copyOf(problems);
    }

    /** Returns true when the file has no problems. */
    public boolean isValid() {
        return problems.isEmpty();
    }

    /** Returns the entries, or throws when the file has any problem. */
    public List<T> entriesOrThrow() {
        if (!isValid()) {
            throw new DataValidationException(problems);
        }
        return entries;
    }
}
