package za.co.screenwise.core.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.StringReader;
import java.util.List;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.data.CsvReader.Row;

class CsvReaderTest {

    private static List<Row> read(String text) throws Exception {
        return CsvReader.read(new StringReader(text));
    }

    @Test
    void aFieldAtTheLimitIsRead() throws Exception {
        String longest = "a".repeat(CsvReader.MAX_FIELD_LENGTH);

        assertThat(read(longest + ",\"" + longest + "\"\n"))
                .containsExactly(new Row(1, List.of(longest, longest)));
    }

    @Test
    void aFieldOverTheLimitIsASyntaxProblemNamingTheLineNotTheText() {
        String tooLong = "zz".repeat(CsvReader.MAX_FIELD_LENGTH);

        for (String text : List.of("a\n" + tooLong + "\n", "a\n\"" + tooLong + "\"\n")) {
            assertThatThrownBy(() -> read(text))
                    .isInstanceOfSatisfying(CsvReader.SyntaxException.class, e -> {
                        assertThat(e.line()).isEqualTo(2);
                        assertThat(e.problem())
                                .isEqualTo("field longer than " + CsvReader.MAX_FIELD_LENGTH + " characters")
                                .doesNotContain("zz");
                    });
        }
    }

    @Test
    void readsPlainRowsWithTheirLineNumbers() throws Exception {
        assertThat(read("a,b\nc,d\n")).containsExactly(new Row(1, List.of("a", "b")), new Row(2, List.of("c", "d")));
    }

    @Test
    void keepsEmptyFields() throws Exception {
        assertThat(read(",a,\n")).containsExactly(new Row(1, List.of("", "a", "")));
    }

    @Test
    void readsTheLastRowWithoutATrailingNewline() throws Exception {
        assertThat(read("a,b")).containsExactly(new Row(1, List.of("a", "b")));
    }

    @Test
    void readsATrailingEmptyFieldWithoutANewline() throws Exception {
        assertThat(read("a,")).containsExactly(new Row(1, List.of("a", "")));
    }

    @Test
    void acceptsWindowsAndOldMacLineEndings() throws Exception {
        assertThat(read("a\r\nb\rc"))
                .containsExactly(new Row(1, List.of("a")), new Row(2, List.of("b")), new Row(3, List.of("c")));
    }

    @Test
    void aLoneCarriageReturnAfterAClosingQuoteKeepsTheNextCharacter() throws Exception {
        assertThat(read("\"a\"\rb,c\r")).containsExactly(new Row(1, List.of("a")), new Row(2, List.of("b", "c")));
    }

    @Test
    void aLoneCarriageReturnAfterAClosingQuoteBeforeAnotherQuotedField() throws Exception {
        assertThat(read("\"a\",\"b\"\r\"c\"")).containsExactly(new Row(1, List.of("a", "b")), new Row(2, List.of("c")));
    }

    @Test
    void aCrlfAfterAClosingQuoteEndsTheRow() throws Exception {
        assertThat(read("\"a\"\r\nb")).containsExactly(new Row(1, List.of("a")), new Row(2, List.of("b")));
    }

    @Test
    void acceptsACarriageReturnAtTheVeryEnd() throws Exception {
        assertThat(read("a\r")).containsExactly(new Row(1, List.of("a")));
    }

    @Test
    void stripsAByteOrderMark() throws Exception {
        assertThat(read("\uFEFFid,term\n")).containsExactly(new Row(1, List.of("id", "term")));
    }

    @Test
    void skipsBlankLinesButCountsThem() throws Exception {
        assertThat(read("a\n\n\nb\n")).containsExactly(new Row(1, List.of("a")), new Row(4, List.of("b")));
    }

    @Test
    void readsNothingFromAnEmptyInput() throws Exception {
        assertThat(read("")).isEmpty();
    }

    @Test
    void quotedFieldsMayHoldCommasQuotesAndNewlines() throws Exception {
        assertThat(read("\"a,b\",\"say \"\"hi\"\"\",\"x\ny\"\nnext\n"))
                .containsExactly(new Row(1, List.of("a,b", "say \"hi\"", "x\ny")), new Row(3, List.of("next")));
    }

    @Test
    void aQuotedEmptyFieldIsEmpty() throws Exception {
        assertThat(read("\"\",a\n")).containsExactly(new Row(1, List.of("", "a")));
    }

    @Test
    void rejectsAnUnterminatedQuoteNamingTheLineItStartedOn() {
        assertThatThrownBy(() -> read("a\n\"open\nstill open\n"))
                .isInstanceOfSatisfying(
                        CsvReader.SyntaxException.class,
                        e -> assertThat(e.line()).isEqualTo(2))
                .hasMessageContaining("unterminated quoted field");
    }

    @Test
    void rejectsTextAfterAClosingQuote() {
        assertThatThrownBy(() -> read("a\n\"quoted\"tail\n"))
                .isInstanceOfSatisfying(
                        CsvReader.SyntaxException.class,
                        e -> assertThat(e.line()).isEqualTo(2))
                .hasMessageContaining("after a closing quote");
    }

    @Test
    void rejectsAQuoteInsideAnUnquotedField() {
        assertThatThrownBy(() -> read("ab\"c\n"))
                .isInstanceOfSatisfying(
                        CsvReader.SyntaxException.class,
                        e -> assertThat(e.line()).isEqualTo(1))
                .hasMessageContaining("inside an unquoted field");
    }

    @Test
    void syntaxErrorsNeverEchoTheText() {
        assertThatThrownBy(() -> read("\"zzbadword")).hasMessageNotContaining("zzbadword");
        assertThatThrownBy(() -> read("\"zzbadword\"zzslur"))
                .hasMessageNotContaining("zzbadword")
                .hasMessageNotContaining("zzslur");
    }
}
