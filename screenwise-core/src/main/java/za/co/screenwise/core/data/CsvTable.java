package za.co.screenwise.core.data;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import za.co.screenwise.core.data.CsvReader.Row;

/** Reads a CSV file with a fixed header and hands back its data rows. The id is always the first column. */
final class CsvTable {

    private CsvTable() {}

    /**
     * Returns the data rows that have the right number of fields. A syntax error, an empty file or a
     * wrong header is reported and yields no rows at all, because nothing after it can be trusted.
     */
    static List<Row> dataRows(Reader in, List<String> header, Pattern idPattern, Problems problems) throws IOException {
        List<Row> rows;
        try {
            rows = CsvReader.read(in);
        } catch (CsvReader.SyntaxException e) {
            problems.add(e.line(), Optional.empty(), e.problem());
            return List.of();
        }
        if (rows.isEmpty()) {
            problems.wholeFile("file is empty; expected a header row");
            return List.of();
        }
        Row first = rows.getFirst();
        if (!first.fields().equals(header)) {
            problems.add(first.line(), Optional.empty(), "header must be exactly: " + String.join(",", header));
            return List.of();
        }
        List<Row> data = new ArrayList<>();
        for (Row row : rows.subList(1, rows.size())) {
            if (row.fields().size() == header.size()) {
                data.add(row);
            } else {
                problems.add(
                        row.line(),
                        Problems.safeId(row.fields().getFirst(), idPattern),
                        "expected " + header.size() + " fields, found "
                                + row.fields().size());
            }
        }
        return data;
    }
}
