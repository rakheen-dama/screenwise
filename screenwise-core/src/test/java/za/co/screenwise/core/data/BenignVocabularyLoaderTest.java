package za.co.screenwise.core.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.StringReader;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class BenignVocabularyLoaderTest {

    private static final String SOURCE = "benign-vocab/words-zz.txt";

    private static final String HEADER =
            "# kind: WORD\n# languages: en|zu\n# source: synthetic fixture\n# licence: n/a\n";

    private static ParseResult<BenignVocabulary> parse(String text) throws Exception {
        return BenignVocabularyLoader.parse(SOURCE, new StringReader(text));
    }

    private static ParseResult<BenignVocabulary> parseCandidate(String text) throws Exception {
        return BenignVocabularyLoader.parse(SOURCE, new StringReader(text), Origin.CANDIDATE);
    }

    private static List<String> messages(String text) throws Exception {
        return parse(text).problems().stream().map(DataProblem::message).toList();
    }

    @Test
    void readsTheHeaderAndTokens() throws Exception {
        ParseResult<BenignVocabulary> result = parse(HEADER + "stokvel\n\n# a comment\nclub\n");

        assertThat(result.problems()).isEmpty();
        assertThat(result.entries())
                .containsExactly(new BenignVocabulary(
                        VocabularyKind.WORD,
                        List.of("en", "zu"),
                        "synthetic fixture",
                        "n/a",
                        List.of("stokvel", "club")));
    }

    @Test
    void acceptsAByteOrderMarkAndWindowsLineEnds() throws Exception {
        assertThat(parse("\uFEFF" + HEADER.replace("\n", "\r\n") + "club\r\n")
                        .entries()
                        .getFirst()
                        .tokens())
                .containsExactly("club");
    }

    @Test
    void ignoresUnknownHeaderKeysAndFreeComments() throws Exception {
        assertThat(parse("# status: DRAFT\n# free text here\n" + HEADER + "club\n")
                        .problems())
                .isEmpty();
    }

    @Test
    void loadReturnsTheVocabularyOrThrows() throws Exception {
        assertThat(BenignVocabularyLoader.load(SOURCE, new StringReader(HEADER + "club\n"))
                        .tokens())
                .containsExactly("club");
        assertThatThrownBy(() -> BenignVocabularyLoader.load(SOURCE, new StringReader("club\n")))
                .isInstanceOf(DataValidationException.class)
                .hasMessageContaining(SOURCE + ": header needs # kind:");
    }

    @ParameterizedTest
    @ValueSource(strings = {"kind", "languages", "source", "licence"})
    void everyHeaderKeyIsRequired(String key) throws Exception {
        String header = HEADER.lines()
                .filter(line -> !line.startsWith("# " + key + ":"))
                .map(line -> line + "\n")
                .reduce("", String::concat);

        ParseResult<BenignVocabulary> result = parse(header + "club\n");

        assertThat(result.problems()).extracting(DataProblem::message).containsExactly("header needs # " + key + ":");
        assertThat(result.problems().getFirst().line()).isZero();
    }

    @Test
    void anEmptyHeaderValueCountsAsMissing() throws Exception {
        assertThat(messages(HEADER.replace("n/a", "") + "club\n")).containsExactly("header needs # licence:");
    }

    @Test
    void rejectsARepeatedHeaderKey() throws Exception {
        assertThat(messages(HEADER + "# kind: NAME\n")).contains("header key kind appears twice");
    }

    @Test
    void headerKeysAfterTheFirstTokenAreOnlyComments() throws Exception {
        assertThat(messages("# kind: WORD\n# languages: en\nclub\n# source: x\n# licence: y\n"))
                .containsExactly("header needs # source:", "header needs # licence:");
    }

    @Test
    void rejectsAnUnknownKind() throws Exception {
        assertThat(messages(HEADER.replace("WORD", "WORDS") + "club\n")).containsExactly("kind has an unknown value");
    }

    @ParameterizedTest
    @ValueSource(strings = {"EN", "en||zu", "en| zu"})
    void rejectsBadLanguages(String languages) throws Exception {
        assertThat(messages(HEADER.replace("en|zu", languages) + "club\n"))
                .containsExactly("languages must be BCP 47 tags or lower-case variety names");
    }

    @Test
    void rejectsAFileWithNoTokens() throws Exception {
        assertThat(messages(HEADER)).containsExactly("file has no tokens");
    }

    @Test
    void rejectsAnUpperCaseToken() throws Exception {
        ParseResult<BenignVocabulary> result = parse(HEADER + "club\nStokvel\n");

        assertThat(result.problems()).extracting(DataProblem::message).containsExactly("token must be lower case");
        assertThat(result.problems().getFirst().line()).isEqualTo(6);
        assertThat(result.entries()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {" club", "club ", "club\t"})
    void rejectsLeadingOrTrailingWhitespace(String token) throws Exception {
        assertThat(messages(HEADER + token + "\n")).containsExactly("token has leading or trailing whitespace");
    }

    @Test
    void curatedFilesHoldOneTokenPerLine() throws Exception {
        assertThat(messages(HEADER + "burial society\n")).containsExactly("one token per line; found a space");
    }

    @Test
    void candidateFilesMayHoldPhrases() throws Exception {
        assertThat(parseCandidate(HEADER + "burial society\n").problems()).isEmpty();
        assertThat(parseCandidate(HEADER + "st.\n").problems()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"o'brien", "d’arcy-smith", "2024", "ŝoŝo", "🙏", "❤️", "🇿🇦"})
    void aCuratedTokenMayBeAnythingTheEngineReadsAsOneToken(String token) throws Exception {
        assertThat(messages(HEADER + token + "\n")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"st.", "'n", "runners'", "mary--jane", "🔥🔥", "!"})
    void aCuratedTokenTheEngineCannotReadAsOneTokenIsRejected(String token) throws Exception {
        ParseResult<BenignVocabulary> result = parse(HEADER + "club\n" + token + "\n");

        assertThat(result.problems())
                .extracting(DataProblem::message)
                .containsExactly("not one token as the engine reads input (data/benign-vocab/README.md)");
        assertThat(result.problems().getFirst().line()).isEqualTo(6);
    }

    @Test
    void rejectsADuplicateTokenNamingTheFirstLine() throws Exception {
        assertThat(messages(HEADER + "club\nclub\n")).containsExactly("duplicate token; first on line 5");
    }

    @Test
    void problemsNeverRepeatTheToken() throws Exception {
        assertThat(parse(HEADER + "ZZBADWORD\n zzbadword\nzz badword\n").problems())
                .isNotEmpty()
                .allSatisfy(problem -> assertThat(problem.toString()).doesNotContainIgnoringCase("zzbadword"));
    }

    @Test
    void vocabulariesPrintTheirSourceAndSizeOnly() throws Exception {
        assertThat(parse(HEADER + "club\nstokvel\n").entries().getFirst())
                .hasToString("BenignVocabulary[kind=WORD, source=synthetic fixture, tokens=2]");
    }
}
