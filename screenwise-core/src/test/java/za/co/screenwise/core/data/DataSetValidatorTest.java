package za.co.screenwise.core.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.StringReader;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DataSetValidatorTest {

    private static final String VOCAB = "# kind: WORD\n# languages: en\n# source: synthetic\n# licence: n/a\nclub\n";

    @ParameterizedTest
    @CsvSource({
        "lexicon/en.csv, LEXICON",
        "lexicon/tsotsitaal.csv, LEXICON",
        "examples/lexicon-synthetic.csv, LEXICON",
        "candidates/profanitybench/zu.candidates.csv, LEXICON_CANDIDATE",
        "restricted-names/restricted-names.csv, RESTRICTED_NAMES",
        "examples/restricted-names-synthetic.csv, RESTRICTED_NAMES",
        "benign-vocab/names-first-za.txt, BENIGN_VOCABULARY",
        "examples/benign-vocab-synthetic.txt, BENIGN_VOCABULARY",
        "candidates/profanitybench/benign-vocab.candidates.txt, BENIGN_VOCABULARY_CANDIDATE",
        "golden-set/v1.jsonl, GOLDEN_SET",
        "examples/golden-set-synthetic.jsonl, GOLDEN_SET",
        "golden-set/baseline.json, GOLDEN_SET_BASELINE",
        "golden-set/Traps.jsonl, UNRECOGNISED",
        "golden-set/zz badword.jsonl, UNRECOGNISED",
        "golden-set/other.json, UNRECOGNISED",
        "examples/baseline.json, UNRECOGNISED",
        "README.md, DOCUMENTATION",
        "CLAUDE.md, DOCUMENTATION",
        "candidates/profanitybench/REPORT.md, DOCUMENTATION",
        ".DS_Store, IGNORED",
        "lexicon/.gitkeep, IGNORED",
        "lexicon/en.xlsx, UNRECOGNISED",
        "lexicon/sub/en.csv, UNRECOGNISED",
        "examples/other.csv, UNRECOGNISED",
        "notes.txt, UNRECOGNISED",
        "restricted-names/restricted-names.txt, UNRECOGNISED",
        "candidates/x.json, UNRECOGNISED"
    })
    void classifiesPathsUnderData(String path, DataFileKind kind) {
        assertThat(DataFileKind.classify(path)).isEqualTo(kind);
    }

    @Test
    void acceptsWindowsSeparators() {
        assertThat(DataFileKind.classify("lexicon\\en.csv")).isEqualTo(DataFileKind.LEXICON);
    }

    @Test
    void validFilesOfEveryKindPass() throws Exception {
        DataSetValidator validator = new DataSetValidator();

        validator.check("lexicon/zz.csv", LexiconLoaderTest.VALID.reader());
        validator.check(
                "candidates/src/zz.candidates.csv",
                LexiconLoaderTest.VALID
                        .with("id", "PB-zz-1")
                        .with("status", "DRAFT")
                        .reader());
        validator.check("restricted-names/restricted-names.csv", RestrictedNameLoaderTest.VALID.reader());
        validator.check("benign-vocab/words.txt", new StringReader(VOCAB));
        validator.check(
                "candidates/src/benign.candidates.txt", new StringReader(VOCAB.replace("club", "burial society")));
        validator.check("golden-set/v1.jsonl", new StringReader("not checked here"));
        validator.check("golden-set/baseline.json", new StringReader("not checked here either"));
        validator.check("README.md", new StringReader("docs"));

        assertThat(validator.problems()).isEmpty();
        assertThat(validator.filesChecked()).isEqualTo(5);
    }

    @Test
    void aVocabularyTokenThatIsAlsoALexiconSpellingIsAFindingByLineAndId() throws Exception {
        DataSetValidator validator = new DataSetValidator();

        // Vocabulary first, as a sorted walk of data/ reads it.
        validator.check("benign-vocab/words.txt", new StringReader(VOCAB + "zzbadwerd\nstokvel\nzzbadword\n"));
        validator.check("lexicon/zz.csv", LexiconLoaderTest.VALID.reader());

        assertThat(validator.problems()).isEmpty();
        assertThat(validator.findings())
                .containsExactly(
                        new DataProblem(
                                "benign-vocab/words.txt",
                                6,
                                Optional.of("LEX-zz-0001"),
                                "token is also a variant of this lexicon entry"),
                        new DataProblem(
                                "benign-vocab/words.txt",
                                8,
                                Optional.of("LEX-zz-0001"),
                                "token is also the term of this lexicon entry"));
        assertThat(validator.findings()).extracting(DataProblem::toString).noneMatch(line -> line.contains("zzbad"));
    }

    @Test
    void findingsCoverCandidatesOnBothSidesAndSkipRetiredEntries() throws Exception {
        DataSetValidator validator = new DataSetValidator();

        validator.check(
                "lexicon/zz.csv",
                LexiconLoaderTest.VALID.with("status", "RETIRED").reader());
        validator.check(
                "candidates/src/zz.candidates.csv",
                LexiconLoaderTest.VALID
                        .with("id", "PB-zz-1")
                        .with("term", "zzmild")
                        .with("variants", "")
                        .with("allow_phrases", "")
                        .with("status", "DRAFT")
                        .reader());
        validator.check("candidates/src/benign.candidates.txt", new StringReader(VOCAB + "zzmild\nzzbadword\n"));

        assertThat(validator.problems()).isEmpty();
        assertThat(validator.findings())
                .containsExactly(new DataProblem(
                        "candidates/src/benign.candidates.txt",
                        6,
                        Optional.of("PB-zz-1"),
                        "token is also the term of this lexicon entry"));
    }

    @Test
    void findingsCompareComposedAndDecomposedSpellingsAlike() throws Exception {
        DataSetValidator validator = new DataSetValidator();

        validator.check(
                "lexicon/zz.csv",
                LexiconLoaderTest.VALID
                        .with("term", "zzb\u00e4dword")
                        .with("allow_phrases", "")
                        .reader());
        validator.check("benign-vocab/words.txt", new StringReader(VOCAB + "zzba\u0308dword\n"));

        assertThat(validator.findings()).extracting(DataProblem::line).containsExactly(6);
    }

    @Test
    void findingsCompareADecomposedTermWithAComposedToken() throws Exception {
        DataSetValidator validator = new DataSetValidator();

        validator.check(
                "lexicon/zz.csv",
                LexiconLoaderTest.VALID
                        .with("term", "zzba\u0308dword")
                        .with("allow_phrases", "")
                        .reader());
        validator.check("benign-vocab/words.txt", new StringReader(VOCAB + "zzb\u00e4dword\n"));

        assertThat(validator.findings()).extracting(DataProblem::line).containsExactly(6);
    }

    @Test
    void aTokenThatIsASpellingOnceMarksAreDroppedIsAFindingInEitherDirection() throws Exception {
        DataSetValidator validator = new DataSetValidator();

        validator.check(
                "lexicon/zz.csv",
                LexiconLoaderTest.VALID
                        .with("term", "zzbádword")
                        .with("allow_phrases", "")
                        .reader());
        // The term's marks dropped, the variant's word with a mark, the same with a mark elsewhere, and neither.
        validator.check(
                "benign-vocab/words.txt", new StringReader(VOCAB + "zzbadword\nzzbädwerd\nzzbadwórd\nzzbadwird\n"));

        assertThat(validator.problems()).isEmpty();
        assertThat(validator.findings())
                .containsExactly(
                        new DataProblem(
                                "benign-vocab/words.txt",
                                6,
                                Optional.of("LEX-zz-0001"),
                                "token is also the term of this lexicon entry once marks are dropped"),
                        new DataProblem(
                                "benign-vocab/words.txt",
                                7,
                                Optional.of("LEX-zz-0001"),
                                "token is also a variant of this lexicon entry once marks are dropped"),
                        new DataProblem(
                                "benign-vocab/words.txt",
                                8,
                                Optional.of("LEX-zz-0001"),
                                "token is also the term of this lexicon entry once marks are dropped"));
    }

    @Test
    void aTokenSpelledAsTheTermIsOneFindingNotTwo() throws Exception {
        DataSetValidator validator = new DataSetValidator();

        validator.check(
                "lexicon/zz.csv",
                LexiconLoaderTest.VALID
                        .with("term", "zzbádword")
                        .with("allow_phrases", "")
                        .reader());
        validator.check("benign-vocab/words.txt", new StringReader(VOCAB + "zzbádword\n"));

        assertThat(validator.findings())
                .extracting(DataProblem::message)
                .containsExactly("token is also the term of this lexicon entry");
    }

    @Test
    void aUniversalSpellingOnceMarksAreDroppedIsNotAnExpectedFinding() throws Exception {
        DataSetValidator validator = new DataSetValidator();

        validator.check("benign-vocab/words.txt", new StringReader(VOCAB + "zzéverywhere\n"));
        validator.check("lexicon/all.csv", UNIVERSAL.reader());

        assertThat(validator.findings())
                .extracting(DataProblem::message)
                .containsExactly("token is also the term of this universal lexicon entry once marks are dropped");
    }

    @Test
    void validDataWithoutOverlapHasNoFindings() throws Exception {
        DataSetValidator validator = new DataSetValidator();

        validator.check("lexicon/zz.csv", LexiconLoaderTest.VALID.reader());
        validator.check("benign-vocab/words.txt", new StringReader(VOCAB));

        assertThat(validator.findings()).isEmpty();
    }

    @Test
    void candidateRulesApplyUnderCandidates() throws Exception {
        DataSetValidator validator = new DataSetValidator();

        validator.check("candidates/src/zz.candidates.csv", LexiconLoaderTest.VALID.reader());

        assertThat(validator.problems())
                .extracting(DataProblem::message)
                .containsExactly("candidate rows must have status DRAFT");
    }

    @Test
    void curatedRulesApplyToCuratedVocabulary() throws Exception {
        DataSetValidator validator = new DataSetValidator();

        validator.check("benign-vocab/words.txt", new StringReader(VOCAB.replace("club", "burial society")));

        assertThat(validator.problems())
                .extracting(DataProblem::message)
                .containsExactly("one token per line; found a space");
    }

    @Test
    void reportsAnUnrecognisedFile() throws Exception {
        DataSetValidator validator = new DataSetValidator();

        validator.check("lexicon/en.xlsx", new StringReader(""));

        assertThat(validator.problems())
                .extracting(DataProblem::toString)
                .containsExactly("lexicon/en.xlsx: not a recognised data file; see data/README.md");
    }

    @Test
    void findsALexiconIdDuplicatedAcrossFiles() throws Exception {
        DataSetValidator validator = new DataSetValidator();

        validator.check("lexicon/en.csv", LexiconLoaderTest.VALID.reader());
        validator.check("lexicon/af.csv", LexiconLoaderTest.VALID.reader());

        assertThat(validator.problems())
                .extracting(DataProblem::toString)
                .containsExactly("lexicon/af.csv:2: [LEX-zz-0001] duplicate id; first defined at lexicon/en.csv:2");
    }

    @Test
    void findsARestrictedNameIdDuplicatedAcrossFiles() throws Exception {
        DataSetValidator validator = new DataSetValidator();

        validator.check("restricted-names/restricted-names.csv", RestrictedNameLoaderTest.VALID.reader());
        validator.check("examples/restricted-names-synthetic.csv", RestrictedNameLoaderTest.VALID.reader());

        assertThat(validator.problems())
                .extracting(DataProblem::message)
                .containsExactly("duplicate id; first defined at restricted-names/restricted-names.csv:2");
    }

    @Test
    void lexiconAndRestrictedNameIdsAreSeparateNamespaces() throws Exception {
        DataSetValidator validator = new DataSetValidator();

        validator.check("lexicon/en.csv", LexiconLoaderTest.VALID.reader());
        validator.check("restricted-names/restricted-names.csv", RestrictedNameLoaderTest.VALID.reader());

        assertThat(validator.problems()).isEmpty();
    }

    // --- universal entries (T-048)

    private static final CsvFixture UNIVERSAL =
            LexiconLoaderTest.UNIVERSAL.with("term", "zzeverywhere").with("variants", "zzeverywear");

    @Test
    void aSpellingActiveInAllCsvAndInALanguageFileIsRefusedNamingBothIds() throws Exception {
        DataSetValidator validator = new DataSetValidator();

        // The language file first, as a sorted walk of data/ reads it, so the check waits for every file.
        String languageFile =
                LexiconLoaderTest.VALID.with("variants", "zzeverywhere").text()
                        + LexiconLoaderTest.VALID
                                .with("id", "LEX-zz-0002")
                                .with("term", "zzeverywear")
                                .with("variants", "")
                                .with("allow_phrases", "")
                                .row()
                        + "\n";
        validator.check("lexicon/en.csv", new StringReader(languageFile));
        validator.check("lexicon/all.csv", UNIVERSAL.reader());

        assertThat(validator.problems())
                .extracting(DataProblem::toString)
                .containsExactly(
                        "lexicon/en.csv:2: [LEX-zz-0001] a spelling is also ACTIVE in universal entry LEX-all-0001;"
                                + " keep it in all.csv or in one language file, not both",
                        "lexicon/en.csv:3: [LEX-zz-0002] a spelling is also ACTIVE in universal entry LEX-all-0001;"
                                + " keep it in all.csv or in one language file, not both");
    }

    @Test
    void aSpellingThatIsNotActiveOnBothSidesIsNotAClash() throws Exception {
        for (String status : new String[] {"DRAFT", "RETIRED"}) {
            DataSetValidator languageSide = new DataSetValidator();
            languageSide.check("lexicon/all.csv", UNIVERSAL.reader());
            languageSide.check(
                    "lexicon/en.csv",
                    LexiconLoaderTest.VALID
                            .with("variants", "zzeverywhere")
                            .with("status", status)
                            .reader());
            DataSetValidator universalSide = new DataSetValidator();
            universalSide.check(
                    "lexicon/all.csv", UNIVERSAL.with("status", status).reader());
            universalSide.check(
                    "lexicon/en.csv",
                    LexiconLoaderTest.VALID.with("variants", "zzeverywhere").reader());

            assertThat(languageSide.problems()).as(status).isEmpty();
            assertThat(universalSide.problems()).as(status).isEmpty();
        }
    }

    @Test
    void languageFilesMayShareASpelling() throws Exception {
        DataSetValidator validator = new DataSetValidator();

        validator.check("lexicon/en.csv", LexiconLoaderTest.VALID.reader());
        validator.check(
                "lexicon/af.csv",
                LexiconLoaderTest.VALID.with("id", "LEX-af-0001").reader());

        assertThat(validator.problems()).isEmpty();
    }

    @Test
    void aVocabularyTokenThatIsAUniversalSpellingIsAnExpectedFinding() throws Exception {
        DataSetValidator validator = new DataSetValidator();

        validator.check("benign-vocab/words.txt", new StringReader(VOCAB + "zzeverywhere\nzzeverywear\n"));
        validator.check("lexicon/all.csv", UNIVERSAL.reader());

        assertThat(validator.problems()).isEmpty();
        assertThat(validator.findings())
                .containsExactly(
                        new DataProblem(
                                "benign-vocab/words.txt",
                                6,
                                Optional.of("LEX-all-0001"),
                                "token is also the term of this universal lexicon entry;"
                                        + " expected, the term is blocked in every language"),
                        new DataProblem(
                                "benign-vocab/words.txt",
                                7,
                                Optional.of("LEX-all-0001"),
                                "token is also a variant of this universal lexicon entry;"
                                        + " expected, the term is blocked in every language"));
    }
}
