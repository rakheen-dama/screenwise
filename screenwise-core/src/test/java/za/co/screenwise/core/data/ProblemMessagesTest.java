package za.co.screenwise.core.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Whatever lands in whichever columns, no problem message, exception message or {@code toString}
 * contains it. Each case puts a marker (the synthetic token {@code zzbadword}, alone or with a
 * suffix, which occurs in no rule text or column name) into one column or into every column at
 * once, in every shape. That holds for the id column too: id patterns leave no room for free text,
 * so an id-shaped value carrying a term is malformed and never printed.
 *
 * <p>Deterministic by design: a failure names its column set, shape and marker.
 */
class ProblemMessagesTest {

    private static final List<String> MARKERS = List.of("zzbadword", "zzbadwordqx");
    private static final int SHAPES = 8;

    @ParameterizedTest(name = "{0} as shape {1} with {2}")
    @MethodSource("lexiconCases")
    void lexiconProblemsNeverContainFieldText(Set<String> columns, int shape, String marker) {
        CsvFixture fixture = LexiconLoaderTest.VALID;
        for (String column : columns) {
            fixture = fixture.with(column, shaped(marker, shape));
        }
        String text = fixture.textWithSecondRow(fixture.value("id"));

        assertNoMarker(marker, () -> LexiconLoader.parse("lexicon/zz.csv", new StringReader(text)));
    }

    @ParameterizedTest(name = "{0} as shape {1} with {2}")
    @MethodSource("restrictedNameCases")
    void restrictedNameProblemsNeverContainFieldText(Set<String> columns, int shape, String marker) {
        CsvFixture fixture = RestrictedNameLoaderTest.VALID;
        for (String column : columns) {
            fixture = fixture.with(column, shaped(marker, shape));
        }
        String text = fixture.textWithSecondRow(fixture.value("id"));

        assertNoMarker(marker, () -> RestrictedNameLoader.parse("restricted-names/rn.csv", new StringReader(text)));
    }

    @ParameterizedTest(name = "shape {0} with {1}")
    @MethodSource("shapeCases")
    void vocabularyProblemsNeverContainTokenText(int shape, String marker) {
        String line = shaped(marker, shape);
        String text = "# kind: " + line + "\n# languages: " + line + "\n# source: s\n# licence: l\n" + line + "\n"
                + line + "\n";

        assertNoMarker(marker, () -> BenignVocabularyLoader.parse("benign-vocab/v.txt", new StringReader(text)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("markers")
    void csvSyntaxProblemsNeverContainText(String marker) {
        String text = String.join(",", LexiconLoader.COLUMNS) + "\n\"" + marker + "\"" + marker + "\n\"" + marker;

        assertNoMarker(marker, () -> LexiconLoader.parse("lexicon/zz.csv", new StringReader(text)));
    }

    static Stream<String> markers() {
        return MARKERS.stream();
    }

    static Stream<Arguments> shapeCases() {
        List<Arguments> cases = new ArrayList<>();
        for (int shape = 0; shape < SHAPES; shape++) {
            for (String marker : MARKERS) {
                cases.add(Arguments.of(shape, marker));
            }
        }
        return cases.stream();
    }

    static Stream<Arguments> lexiconCases() {
        return columnCases(LexiconLoader.COLUMNS);
    }

    static Stream<Arguments> restrictedNameCases() {
        return columnCases(RestrictedNameLoader.COLUMNS);
    }

    /** Each column alone, then all columns together, in every shape, with every marker. */
    private static Stream<Arguments> columnCases(List<String> columns) {
        List<Set<String>> columnSets = new ArrayList<>();
        for (String column : columns) {
            columnSets.add(Set.of(column));
        }
        columnSets.add(Set.copyOf(columns));
        List<Arguments> cases = new ArrayList<>();
        for (Set<String> set : columnSets) {
            for (int shape = 0; shape < SHAPES; shape++) {
                for (String marker : MARKERS) {
                    cases.add(Arguments.of(set, shape, marker));
                }
            }
        }
        return cases.stream();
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

    /** The marker as a plain value, padded, upper-cased, as a list, inside a phrase, or inside something id-shaped. */
    private static String shaped(String marker, int shape) {
        return switch (shape) {
            case 0 -> marker;
            case 1 -> " " + marker;
            case 2 -> marker.toUpperCase(Locale.ROOT);
            case 3 -> marker + "|" + marker;
            case 4 -> "lime " + marker + " pickle";
            case 5 -> "LEX-" + marker + "-1";
            case 6 -> "RN-" + marker + "-1";
            default -> marker.toUpperCase(Locale.ROOT) + "-1";
        };
    }
}
