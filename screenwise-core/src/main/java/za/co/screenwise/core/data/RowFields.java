package za.co.screenwise.core.data;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import za.co.screenwise.core.data.CsvReader.Row;

/**
 * Typed access to one CSV row. Every accessor reports what is wrong by column name and returns
 * null, so the caller can skip the rules that depend on that field. No message contains a value.
 */
final class RowFields {

    private final List<String> header;
    private final Row row;
    private final Problems problems;
    private final Optional<String> id;

    RowFields(List<String> header, Row row, Pattern idPattern, Problems problems) {
        this.header = header;
        this.row = row;
        this.problems = problems;
        this.id = Problems.safeId(row.fields().getFirst(), idPattern);
    }

    int line() {
        return row.line();
    }

    Optional<String> id() {
        return id;
    }

    void problem(String message) {
        problems.add(row.line(), id, message);
    }

    /** Returns true when the field is empty, without reporting anything. */
    boolean isEmpty(String column) {
        return row.fields().get(header.indexOf(column)).isEmpty();
    }

    /** The value, "" when an optional field is empty, or null when it is missing or badly spaced. */
    @Nullable
    String text(String column, boolean required) {
        String value = row.fields().get(header.indexOf(column));
        if (value.isEmpty()) {
            if (required) {
                problem("column " + column + " is required");
                return null;
            }
            return "";
        }
        if (!value.equals(value.strip())) {
            problem("column " + column + " has leading or trailing whitespace");
            return null;
        }
        return value;
    }

    /** A {@code |}-separated list, empty when an optional field is empty, or null when it is malformed. */
    @Nullable
    List<String> list(String column, boolean required) {
        String value = text(column, required);
        if (value == null || value.isEmpty()) {
            return value == null ? null : List.of();
        }
        String[] items = value.split("\\|", -1);
        for (String item : items) {
            if (item.isEmpty()) {
                problem("column " + column + " has an empty item");
                return null;
            }
            if (!item.equals(item.strip())) {
                problem("column " + column + " has leading or trailing whitespace");
                return null;
            }
        }
        return List.of(items);
    }

    /** The constant named exactly by the field, or null when it is empty, missing or unknown. */
    <E extends Enum<E>> @Nullable E enumValue(String column, Class<E> type, boolean required) {
        String value = text(column, required);
        if (value == null || value.isEmpty()) {
            return null;
        }
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            problem("column " + column + " has an unknown value");
            return null;
        }
    }
}
