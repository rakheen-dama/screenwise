package za.co.screenwise.core.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.StringReader;
import java.util.Locale;
import java.util.Set;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * Whatever lands in whichever columns, no problem message, exception message or {@code toString}
 * contains it. Each generated value carries a marker, the synthetic token {@code zzbadword} plus
 * random letters, which occurs in no rule text or column name. Ids are the exception: a well-formed
 * id is how problems point at a row.
 */
class ProblemMessagesPropertiesTest {

    @Property
    void lexiconProblemsNeverContainFieldText(
            @ForAll("lexiconColumns") Set<String> columns,
            @ForAll("markers") String marker,
            @ForAll("shapes") int shape) {
        CsvFixture fixture = LexiconLoaderTest.VALID;
        for (String column : columns) {
            fixture = fixture.with(column, shaped(marker, shape, column));
        }
        String text = fixture.textWithSecondRow(fixture.value("id"));

        assertNoMarker(marker, () -> LexiconLoader.parse("lexicon/zz.csv", new StringReader(text)));
    }

    @Property
    void restrictedNameProblemsNeverContainFieldText(
            @ForAll("restrictedColumns") Set<String> columns,
            @ForAll("markers") String marker,
            @ForAll("shapes") int shape) {
        CsvFixture fixture = RestrictedNameLoaderTest.VALID;
        for (String column : columns) {
            fixture = fixture.with(column, shaped(marker, shape, column));
        }
        String text = fixture.textWithSecondRow(fixture.value("id"));

        assertNoMarker(marker, () -> RestrictedNameLoader.parse("restricted-names/rn.csv", new StringReader(text)));
    }

    @Property
    void vocabularyProblemsNeverContainTokenText(@ForAll("markers") String marker, @ForAll("shapes") int shape) {
        String line = shaped(marker, shape, "token");
        String text = "# kind: " + line + "\n# languages: " + line + "\n# source: s\n# licence: l\n" + line + "\n"
                + line + "\n";

        assertNoMarker(marker, () -> BenignVocabularyLoader.parse("benign-vocab/v.txt", new StringReader(text)));
    }

    @Property
    void csvSyntaxProblemsNeverContainText(@ForAll("markers") String marker) {
        String text = String.join(",", LexiconLoader.COLUMNS) + "\n\"" + marker + "\"" + marker + "\n\"" + marker;

        assertNoMarker(marker, () -> LexiconLoader.parse("lexicon/zz.csv", new StringReader(text)));
    }

    private interface Parse {
        ParseResult<?> run() throws Exception;
    }

    private static void assertNoMarker(String marker, Parse parse) {
        ParseResult<?> result;
        try {
            result = parse.run();
        } catch (Exception e) {
            throw new AssertionError("parse threw", e);
        }
        String needle = marker.toLowerCase(Locale.ROOT);
        for (DataProblem problem : result.problems()) {
            assertThat(problem.toString().toLowerCase(Locale.ROOT)).doesNotContain(needle);
        }
        if (!result.isValid()) {
            assertThat(new DataValidationException(result.problems())).message().doesNotContainIgnoringCase(needle);
        }
        for (Object entry : result.entries()) {
            assertThat(entry.toString().toLowerCase(Locale.ROOT)).doesNotContain(needle);
        }
    }

    /**
     * The marker as a plain value, padded, upper-cased, as a list, inside a phrase, or shaped like an
     * id. A well-formed id is printed by design, so the id column never gets the id shape.
     */
    private static String shaped(String marker, int shape, String column) {
        if (column.equals("id") && shape == 5) {
            return marker;
        }
        return switch (shape) {
            case 0 -> marker;
            case 1 -> " " + marker;
            case 2 -> marker.toUpperCase(Locale.ROOT);
            case 3 -> marker + "|" + marker;
            case 4 -> "lime " + marker + " pickle";
            case 5 -> "LEX-" + marker + "-1";
            default -> "RN-" + marker;
        };
    }

    @Provide
    Arbitrary<String> markers() {
        return Arbitraries.strings()
                .withCharRange('a', 'z')
                .ofMinLength(0)
                .ofMaxLength(6)
                .map(s -> "zzbadword" + s);
    }

    @Provide
    Arbitrary<Integer> shapes() {
        return Arbitraries.integers().between(0, 6);
    }

    @Provide
    Arbitrary<Set<String>> lexiconColumns() {
        return Arbitraries.of(LexiconLoader.COLUMNS).set().ofMinSize(1);
    }

    @Provide
    Arbitrary<Set<String>> restrictedColumns() {
        return Arbitraries.of(RestrictedNameLoader.COLUMNS).set().ofMinSize(1);
    }
}
