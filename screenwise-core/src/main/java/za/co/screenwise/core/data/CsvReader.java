package za.co.screenwise.core.data;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads RFC 4180 CSV. Kept in-house because core takes no runtime dependency outside the JDK, and
 * the files are small and hand-edited.
 *
 * <p>Accepts LF, CRLF and CR line endings (a CRLF inside a quoted field becomes LF), strips a
 * leading byte order mark and skips blank lines. Every row carries the physical line it starts on,
 * so error messages can point people at the right place in a spreadsheet export.
 */
final class CsvReader {

    private static final int NONE = -2;

    private final Reader in;
    private int pending = NONE;

    private CsvReader(Reader in) {
        this.in = in;
    }

    /** One record: the line it starts on (1-based) and its fields. */
    record Row(int line, List<String> fields) {
        Row {
            fields = List.copyOf(fields);
        }
    }

    /** A malformed file. The message names the problem and never the text around it. */
    static final class SyntaxException extends Exception {

        private static final long serialVersionUID = 1L;

        private final int line;
        private final String problem;

        SyntaxException(int line, String problem) {
            super(problem);
            this.line = line;
            this.problem = problem;
        }

        int line() {
            return line;
        }

        /** The message, never null. */
        String problem() {
            return problem;
        }
    }

    static List<Row> read(Reader in) throws IOException, SyntaxException {
        return new CsvReader(in).rows();
    }

    private List<Row> rows() throws IOException, SyntaxException {
        List<Row> rows = new ArrayList<>();
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        int line = 1;
        int rowStart = 1;
        boolean afterClosingQuote = false;

        int c = next();
        if (c == '﻿') {
            c = next();
        }
        while (true) {
            if (c == '"' && field.isEmpty() && !afterClosingQuote) {
                line = readQuoted(field, line, rowStart);
                afterClosingQuote = true;
            } else if (c == ',') {
                fields.add(field.toString());
                field.setLength(0);
                afterClosingQuote = false;
            } else if (c == '\n' || c == -1) {
                boolean blank = fields.isEmpty() && field.isEmpty() && !afterClosingQuote;
                if (!blank) {
                    fields.add(field.toString());
                    rows.add(new Row(rowStart, fields));
                }
                if (c == -1) {
                    return rows;
                }
                fields = new ArrayList<>();
                field.setLength(0);
                afterClosingQuote = false;
                line++;
                rowStart = line;
            } else if (afterClosingQuote) {
                throw new SyntaxException(line, "text after a closing quote");
            } else if (c == '"') {
                throw new SyntaxException(line, "quote inside an unquoted field; quote the whole field");
            } else {
                field.append((char) c);
            }
            c = next();
        }
    }

    /** Reads a quoted field after its opening quote. Returns the line the field ends on. */
    private int readQuoted(StringBuilder field, int line, int rowStart) throws IOException, SyntaxException {
        int current = line;
        while (true) {
            int c = next();
            if (c == -1) {
                throw new SyntaxException(rowStart, "unterminated quoted field");
            }
            if (c == '"') {
                int following = next();
                if (following != '"') {
                    pending = following;
                    return current;
                }
            } else if (c == '\n') {
                current++;
            }
            field.append((char) c);
        }
    }

    /** Next character with CRLF and lone CR turned into LF, or -1 at the end. */
    private int next() throws IOException {
        int c;
        if (pending == NONE) {
            c = in.read();
        } else {
            c = pending;
            pending = NONE;
        }
        if (c == '\r') {
            int following = in.read();
            if (following != '\n') {
                pending = following;
            }
            return '\n';
        }
        return c;
    }
}
