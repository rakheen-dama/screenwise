package za.co.screenwise.core.data;

import java.io.StringReader;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Builds a one-row CSV from a valid base row, so each test changes only the column it is about. */
final class CsvFixture {

    private final List<String> header;
    private final Map<String, String> row;

    private CsvFixture(List<String> header, Map<String, String> row) {
        this.header = header;
        this.row = row;
    }

    static CsvFixture of(List<String> header, String... values) {
        Map<String, String> row = new LinkedHashMap<>();
        for (int i = 0; i < header.size(); i++) {
            row.put(header.get(i), values[i]);
        }
        return new CsvFixture(header, row);
    }

    CsvFixture with(String column, String value) {
        if (!row.containsKey(column)) {
            throw new IllegalArgumentException("no column " + column);
        }
        Map<String, String> copy = new LinkedHashMap<>(row);
        copy.put(column, value);
        return new CsvFixture(header, copy);
    }

    String value(String column) {
        String value = row.get(column);
        if (value == null) {
            throw new IllegalArgumentException("no column " + column);
        }
        return value;
    }

    String text() {
        return String.join(",", header) + "\n" + row() + "\n";
    }

    /** The header and this row twice, the second copy with the given id. */
    String textWithSecondRow(String secondId) {
        return text() + with(header.getFirst(), secondId).row() + "\n";
    }

    StringReader reader() {
        return new StringReader(text());
    }

    /** This row alone, as a CSV line without its newline. */
    String row() {
        return row.values().stream().map(CsvFixture::quote).collect(Collectors.joining(","));
    }

    private static String quote(String value) {
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
