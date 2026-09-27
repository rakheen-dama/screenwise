package za.co.screenwise.core.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.StringReader;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

class LexiconLoaderTest {

    private static final String SOURCE = "lexicon/zz.csv";

    static final CsvFixture VALID = CsvFixture.of(
            LexiconLoader.COLUMNS,
            "LEX-zz-0001",
            "zzbadword",
            "zzbadwerd",
            "en|af",
            "PROFANITY",
            "",
            "HIGH",
            "WHOLE_WORD",
            "0",
            "zzbadword lime",
            "ACTIVE",
            "synthetic fixture",
            "");

    private static final CsvFixture SEVERE_LONG = VALID.with("term", "zzslurlongterm")
            .with("variants", "")
            .with("allow_phrases", "")
            .with("severity", "SEVERE");

    private static ParseResult<LexiconEntry> parse(CsvFixture fixture) throws Exception {
        return LexiconLoader.parse(SOURCE, fixture.reader());
    }

    private static ParseResult<LexiconEntry> parseCandidate(CsvFixture fixture) throws Exception {
        return LexiconLoader.parse(SOURCE, fixture.reader(), Origin.CANDIDATE, new IdRegistry());
    }

    private static List<String> messages(ParseResult<?> result) {
        return result.problems().stream().map(DataProblem::message).toList();
    }

    @Test
    void readsEveryColumn() throws Exception {
        ParseResult<LexiconEntry> result = parse(VALID.with("notes", "context"));

        assertThat(result.problems()).isEmpty();
        assertThat(result.entries())
                .containsExactly(new LexiconEntry(
                        "LEX-zz-0001",
                        "zzbadword",
                        List.of("zzbadwerd"),
                        List.of("en", "af"),
                        Category.PROFANITY,
                        Optional.empty(),
                        Severity.HIGH,
                        MatchMode.WHOLE_WORD,
                        0,
                        List.of("zzbadword lime"),
                        EntryStatus.ACTIVE,
                        "synthetic fixture",
                        "context"));
    }

    @Test
    void readsATargetGroupAndEmptyLists() throws Exception {
        LexiconEntry entry = parse(SEVERE_LONG.with("category", "HATE_SPEECH").with("target_group", "RACE"))
                .entries()
                .getFirst();

        assertThat(entry.targetGroup()).contains(TargetGroup.RACE);
        assertThat(entry.variants()).isEmpty();
        assertThat(entry.allowPhrases()).isEmpty();
    }

    @Test
    void loadReturnsOnlyActiveRows() throws Exception {
        String text = VALID.text()
                + VALID.with("id", "LEX-zz-0002").with("status", "DRAFT").row() + "\n"
                + VALID.with("id", "LEX-zz-0003").with("status", "RETIRED").row() + "\n";

        assertThat(LexiconLoader.load(SOURCE, new StringReader(text)))
                .extracting(LexiconEntry::id)
                .containsExactly("LEX-zz-0001");
    }

    @Test
    void loadThrowsOnAnyProblem() {
        assertThatThrownBy(() -> LexiconLoader.load(
                        SOURCE, VALID.with("severity", "HUGE").reader()))
                .isInstanceOfSatisfying(
                        DataValidationException.class,
                        e -> assertThat(e.problems()).hasSize(1))
                .hasMessageContaining(SOURCE + ":2: [LEX-zz-0001]");
    }

    @Test
    void problemsNameFileLineAndId() throws Exception {
        DataProblem problem = parse(VALID.with("severity", "HUGE")).problems().getFirst();

        assertThat(problem.source()).isEqualTo(SOURCE);
        assertThat(problem.line()).isEqualTo(2);
        assertThat(problem.entryId()).contains("LEX-zz-0001");
    }

    @Test
    void aRowWithAProblemIsLeftOut() throws Exception {
        assertThat(parse(VALID.with("severity", "HUGE")).entries()).isEmpty();
    }

    // --- structure

    @Test
    void rejectsAWrongHeader() throws Exception {
        String text = VALID.text().replaceFirst("term", "word");

        assertThat(messages(LexiconLoader.parse(SOURCE, new StringReader(text))))
                .containsExactly("header must be exactly: " + String.join(",", LexiconLoader.COLUMNS));
    }

    @Test
    void rejectsAnEmptyFile() throws Exception {
        ParseResult<LexiconEntry> result = LexiconLoader.parse(SOURCE, new StringReader(""));

        assertThat(messages(result)).containsExactly("file is empty; expected a header row");
        assertThat(result.problems().getFirst().line()).isZero();
    }

    @Test
    void rejectsARowWithTheWrongNumberOfFields() throws Exception {
        String text = VALID.text() + "LEX-zz-0002,zzbadword\n";

        ParseResult<LexiconEntry> result = LexiconLoader.parse(SOURCE, new StringReader(text));

        assertThat(messages(result)).containsExactly("expected 13 fields, found 2");
        assertThat(result.problems().getFirst().entryId()).contains("LEX-zz-0002");
        assertThat(result.entries()).hasSize(1);
    }

    @Test
    void reportsACsvSyntaxErrorWithItsLine() throws Exception {
        String text = VALID.text() + "LEX-zz-0002,\"zzbadword\n";

        ParseResult<LexiconEntry> result = LexiconLoader.parse(SOURCE, new StringReader(text));

        assertThat(messages(result)).containsExactly("unterminated quoted field");
        assertThat(result.problems().getFirst().line()).isEqualTo(3);
    }

    @ParameterizedTest
    @ValueSource(strings = {"term", "provenance", "category"})
    void rejectsLeadingOrTrailingWhitespace(String column) throws Exception {
        String value = VALID.value(column);

        assertThat(messages(parse(VALID.with(column, " " + value))))
                .contains("column " + column + " has leading or trailing whitespace");
    }

    @ParameterizedTest
    @CsvSource({"variants, zzbadwerd||zzbadwurd", "languages, en|", "allow_phrases, |zzbadword lime"})
    void rejectsEmptyListItems(String column, String value) throws Exception {
        assertThat(messages(parse(VALID.with(column, value)))).contains("column " + column + " has an empty item");
    }

    @Test
    void rejectsWhitespaceAroundAListItem() throws Exception {
        assertThat(messages(parse(VALID.with("languages", "en| af"))))
                .contains("column languages has leading or trailing whitespace");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "id",
                "term",
                "languages",
                "category",
                "severity",
                "match_mode",
                "fuzzy_tolerance",
                "status",
                "provenance"
            })
    void rejectsAMissingRequiredField(String column) throws Exception {
        assertThat(messages(parse(VALID.with(column, "")))).contains("column " + column + " is required");
    }

    // --- ids

    @ParameterizedTest
    @ValueSource(
            strings = {
                "LEX-zz",
                "lex-zz-1",
                "LEX-ZZ-1",
                "LEX-zz-x1",
                "PB-zz-1",
                "LEX-z-1",
                "LEX-zzbadword-1",
                "LEX-en-za-1"
            })
    void rejectsAMalformedCuratedId(String id) throws Exception {
        assertThat(messages(parse(VALID.with("id", id)))).containsExactly("id must look like LEX-<lang>-<number>");
    }

    @ParameterizedTest
    @ValueSource(strings = {"LEX-zz-1", "LEX-nso-3", "LEX-en-ZA-0012", "LEX-tsotsitaal-7", "LEX-fanagalo-1"})
    void acceptsCuratedIds(String id) throws Exception {
        assertThat(parse(VALID.with("id", id)).problems()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"zzbadword", "LEX-zzbadword-1", "ZZBADWORD-1", "RN-zzbadword-1"})
    void aMalformedIdIsNotRepeatedInTheProblem(String id) throws Exception {
        DataProblem problem = parse(VALID.with("id", id)).problems().getFirst();

        assertThat(problem.entryId()).isEmpty();
        assertThat(problem.toString()).doesNotContainIgnoringCase("zzbadword");
    }

    @Test
    void aMalformedIdIsNotRepeatedEvenOnARowWithTooFewFields() throws Exception {
        String text = VALID.text() + "LEX-zzbadword-1,x\n";

        assertThat(LexiconLoader.parse(SOURCE, new StringReader(text))
                        .problems()
                        .getFirst()
                        .entryId())
                .isEmpty();
    }

    @Test
    void refusesAnOverlongIdBeforeMatchingIt() throws Exception {
        // As long as a CSV field may be (CsvReader.MAX_FIELD_LENGTH), far past any id: a longer one never
        // reaches the loader, the reader refuses it first.
        String id = ("LEX-zz" + "-1".repeat(CsvReader.MAX_FIELD_LENGTH)).substring(0, CsvReader.MAX_FIELD_LENGTH);

        ParseResult<LexiconEntry> result = parse(VALID.with("id", id));

        assertThat(result.problems())
                .extracting(DataProblem::message)
                .containsExactly("id must look like LEX-<lang>-<number>");
        assertThat(result.problems().getFirst().entryId()).isEmpty();
    }

    @Test
    void aFieldPastTheReaderLimitIsAProblemForTheWholeFile() throws Exception {
        ParseResult<LexiconEntry> result = parse(VALID.with("id", "LEX-zz" + "-1".repeat(10_000)));

        assertThat(result.problems())
                .extracting(DataProblem::message)
                .singleElement()
                .asString()
                .contains("field longer than " + CsvReader.MAX_FIELD_LENGTH + " characters");
        assertThat(result.entries()).isEmpty();
    }

    @Test
    void rejectsADuplicateIdNamingTheFirstLine() throws Exception {
        ParseResult<LexiconEntry> result =
                LexiconLoader.parse(SOURCE, new StringReader(VALID.textWithSecondRow("LEX-zz-0001")));

        assertThat(messages(result)).containsExactly("duplicate id; first defined at " + SOURCE + ":2");
        assertThat(result.problems().getFirst().line()).isEqualTo(3);
        assertThat(result.entries()).hasSize(1);
    }

    // --- the universal file (T-048)

    private static final String UNIVERSAL_SOURCE = "lexicon/all.csv";

    static final CsvFixture UNIVERSAL =
            VALID.with("id", "LEX-all-0001").with("languages", "all").with("allow_phrases", "");

    private static ParseResult<LexiconEntry> parseAt(String source, CsvFixture fixture) throws Exception {
        return LexiconLoader.parse(source, fixture.reader());
    }

    @Test
    void readsAUniversalRowInTheUniversalFile() throws Exception {
        ParseResult<LexiconEntry> result = parseAt(UNIVERSAL_SOURCE, UNIVERSAL);

        assertThat(result.problems()).isEmpty();
        assertThat(result.entries()).singleElement().satisfies(entry -> {
            assertThat(entry.languages()).containsExactly(LanguageTag.ALL);
            assertThat(entry.isUniversal()).isTrue();
        });
    }

    @Test
    void readsAUniversalRowInAnExampleFile() throws Exception {
        // Example files pin every row shape in one file, and data/examples is the prof-test seed.
        assertThat(parseAt("examples/lexicon-synthetic.csv", UNIVERSAL).problems())
                .isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"all|en", "en|all", "all|all"})
    void allMustStandAlone(String languages) throws Exception {
        ParseResult<LexiconEntry> result = parseAt(UNIVERSAL_SOURCE, UNIVERSAL.with("languages", languages));

        assertThat(messages(result)).contains("languages all must stand alone");
        assertThat(result.problems().getFirst().line()).isEqualTo(2);
        assertThat(result.entries()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"LEX-all-ZA-0001, all-ZA", "LEX-zz-0001, all-ZA", "LEX-all-ZA-0001, en"})
    void allTakesNoRegion(String id, String languages) throws Exception {
        // Shaped like a language with a region, it would pass as an ordinary row that only looks universal.
        ParseResult<LexiconEntry> result = parse(VALID.with("id", id).with("languages", languages));

        assertThat(messages(result)).containsExactly("language all takes no region, in the id or in languages");
        assertThat(result.problems().getFirst().line()).isEqualTo(2);
    }

    @Test
    void everyRowOfTheUniversalFileIsUniversal() throws Exception {
        ParseResult<LexiconEntry> result =
                parseAt(UNIVERSAL_SOURCE, UNIVERSAL.with("id", "LEX-zz-0001").with("languages", "en"));

        assertThat(messages(result)).containsExactly("every row in all.csv must have languages all");
        assertThat(result.problems().getFirst().source()).isEqualTo(UNIVERSAL_SOURCE);
        assertThat(result.problems().getFirst().line()).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"lexicon/zz.csv", "lexicon/en.csv", "lexicon/all.csv.bak.csv"})
    void aUniversalRowIsRefusedInALanguageFile(String source) throws Exception {
        ParseResult<LexiconEntry> result = parseAt(source, UNIVERSAL);

        assertThat(messages(result)).containsExactly("languages all belongs in all.csv");
        assertThat(result.problems().getFirst().source()).isEqualTo(source);
        assertThat(result.problems().getFirst().line()).isEqualTo(2);
        assertThat(result.entries()).isEmpty();
    }

    @Test
    void aUniversalRowIsRefusedInACandidateFile() throws Exception {
        ParseResult<LexiconEntry> result =
                parseCandidate(UNIVERSAL.with("id", "PB-all-0001").with("status", "DRAFT"));

        assertThat(messages(result)).containsExactly("languages all belongs in all.csv");
    }

    @Test
    void aUniversalRowNeedsAnAllId() throws Exception {
        ParseResult<LexiconEntry> result = parseAt(UNIVERSAL_SOURCE, UNIVERSAL.with("id", "LEX-en-0001"));

        assertThat(messages(result)).containsExactly("a universal entry's id must look like LEX-all-<number>");
    }

    @Test
    void anAllIdNeedsAUniversalRow() throws Exception {
        ParseResult<LexiconEntry> result = parse(VALID.with("id", "LEX-all-0001"));

        assertThat(messages(result)).containsExactly("an id with language all needs languages all");
    }

    @Test
    void aUniversalRowTakesNoAllowPhrases() throws Exception {
        ParseResult<LexiconEntry> result = parseAt(UNIVERSAL_SOURCE, UNIVERSAL.with("allow_phrases", "zzbadword lime"));

        assertThat(messages(result)).containsExactly("a universal entry takes no allow_phrases");
        assertThat(result.problems().getFirst().line()).isEqualTo(2);
        assertThat(result.entries()).isEmpty();
    }

    // --- enums and values

    @ParameterizedTest
    @CsvSource({
        "category, PROFNITY",
        "category, profanity",
        "target_group, RACES",
        "severity, HUGE",
        "match_mode, FUZZY",
        "status, LIVE"
    })
    void rejectsUnknownEnumValues(String column, String value) throws Exception {
        assertThat(messages(parse(VALID.with(column, value)))).contains("column " + column + " has an unknown value");
    }

    @Test
    void rejectsSeverityNone() throws Exception {
        assertThat(messages(parse(VALID.with("severity", "NONE"))))
                .containsExactly("severity must be LOW, MEDIUM, HIGH or SEVERE");
    }

    @ParameterizedTest
    @ValueSource(strings = {"3", "-1", "one", "01"})
    void rejectsAFuzzyToleranceOutsideZeroToTwo(String value) throws Exception {
        assertThat(messages(parse(VALID.with("fuzzy_tolerance", value))))
                .containsExactly("fuzzy_tolerance must be 0, 1 or 2");
    }

    @ParameterizedTest
    @ValueSource(strings = {"EN", "e", "en_ZA", "en-", "zz9"})
    void rejectsMalformedLanguageTags(String tag) throws Exception {
        assertThat(messages(parse(VALID.with("languages", "af|" + tag))))
                .containsExactly("languages must be BCP 47 tags or lower-case variety names");
    }

    @ParameterizedTest
    @ValueSource(strings = {"en-ZA", "zu", "nso", "tsotsitaal", "fanagalo"})
    void acceptsLanguageTagsAndVarietyNames(String tag) throws Exception {
        assertThat(parse(VALID.with("languages", tag)).problems()).isEmpty();
    }

    @Test
    void rejectsAnUpperCaseTerm() throws Exception {
        assertThat(messages(parse(VALID.with("term", "ZZbadword").with("allow_phrases", ""))))
                .containsExactly("term must be lower case");
    }

    @Test
    void rejectsAnUpperCaseVariant() throws Exception {
        assertThat(messages(parse(VALID.with("variants", "zzBADWERD")))).containsExactly("variants must be lower case");
    }

    // --- target group

    @Test
    void hateSpeechNeedsATargetGroup() throws Exception {
        assertThat(messages(parse(VALID.with("category", "HATE_SPEECH"))))
                .containsExactly("target_group is required for HATE_SPEECH");
    }

    @Test
    void otherCategoriesMayCarryATargetGroup() throws Exception {
        assertThat(parse(VALID.with("category", "VIOLENCE_OR_THREAT").with("target_group", "GENDER"))
                        .problems())
                .isEmpty();
    }

    // --- fuzzy tolerance

    @Test
    void fuzzyOneOnALongHighTermIsAccepted() throws Exception {
        assertThat(parse(SEVERE_LONG.with("fuzzy_tolerance", "1").with("severity", "HIGH"))
                        .problems())
                .isEmpty();
    }

    @Test
    void fuzzyTwoOnATenCodePointSevereTermIsAccepted() throws Exception {
        assertThat(parse(SEVERE_LONG.with("term", "zzslurlong").with("fuzzy_tolerance", "2"))
                        .problems())
                .isEmpty();
    }

    @Test
    void rejectsFuzzyOnAShortTerm() throws Exception {
        assertThat(messages(parse(SEVERE_LONG.with("term", "zzslr").with("fuzzy_tolerance", "1"))))
                .containsExactly("fuzzy_tolerance 1 needs every spelling to be at least 6 code points");
    }

    @Test
    void rejectsFuzzyTwoOnAMediumLengthTerm() throws Exception {
        assertThat(messages(parse(SEVERE_LONG.with("term", "zzslurlon").with("fuzzy_tolerance", "2"))))
                .containsExactly("fuzzy_tolerance 2 needs every spelling to be at least 10 code points");
    }

    @Test
    void theLengthRuleAppliesToVariantsToo() throws Exception {
        assertThat(messages(parse(SEVERE_LONG.with("variants", "zzsl").with("fuzzy_tolerance", "1"))))
                .containsExactly("fuzzy_tolerance 1 needs every spelling to be at least 6 code points");
    }

    @Test
    void lengthIsCountedInCodePoints() throws Exception {
        // "zz" and three supplementary characters: eight UTF-16 units but five code points.
        String fiveCodePoints = "zz\uD835\uDD1F\uD835\uDD1F\uD835\uDD1F";
        assertThat(messages(parse(SEVERE_LONG.with("term", fiveCodePoints).with("fuzzy_tolerance", "1"))))
                .containsExactly("fuzzy_tolerance 1 needs every spelling to be at least 6 code points");
    }

    @Test
    void lengthIsCountedInTheFormTheMatcherCompares() throws Exception {
        // A zero-width space makes six code points as written, five once normalised: the matcher would skip it.
        assertThat(messages(parse(SEVERE_LONG.with("variants", "zzsl\u200Bu").with("fuzzy_tolerance", "1"))))
                .containsExactly("fuzzy_tolerance 1 needs every spelling to be at least 6 code points");
    }

    @ParameterizedTest
    @ValueSource(strings = {"zzslur longterm", "zzslur-longterm", "zzslur's"})
    void rejectsFuzzyOnASpellingOfSeveralWords(String spelling) throws Exception {
        // Fuzzy matching compares one word at a time, so such a spelling would never be fuzzy-matched.
        assertThat(messages(parse(SEVERE_LONG.with("variants", spelling).with("fuzzy_tolerance", "1"))))
                .containsExactly("fuzzy_tolerance above 0 needs every spelling to be one word");
        assertThat(parse(SEVERE_LONG.with("variants", spelling)).problems()).isEmpty();
    }

    @Test
    void theMinimumFuzzyLengthIsReadFromTheConstants() {
        assertThat(LexiconLoader.minimumFuzzyLength(1)).isEqualTo(LexiconLoader.MIN_LENGTH_FOR_TOLERANCE_1);
        assertThat(LexiconLoader.minimumFuzzyLength(2)).isEqualTo(LexiconLoader.MIN_LENGTH_FOR_TOLERANCE_2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"LOW", "MEDIUM"})
    void rejectsFuzzyBelowHighSeverity(String severity) throws Exception {
        assertThat(messages(parse(SEVERE_LONG.with("severity", severity).with("fuzzy_tolerance", "1"))))
                .containsExactly("fuzzy_tolerance above 0 is only for HIGH or SEVERE terms");
    }

    // --- allow-phrases

    @Test
    void rejectsAnAllowPhraseWithoutItsTerm() throws Exception {
        assertThat(messages(parse(VALID.with("allow_phrases", "zzbadword lime|lime pickle"))))
                .containsExactly("every allow_phrase must contain the term or a variant");
    }

    @Test
    void anAllowPhraseMayContainAVariantInAnyCase() throws Exception {
        assertThat(parse(VALID.with("allow_phrases", "ZZBADWERD Lime")).problems())
                .isEmpty();
    }

    // --- candidates

    @Test
    void candidatesAcceptASourcePrefixInTheId() throws Exception {
        assertThat(parseCandidate(VALID.with("id", "PB-en-ZA-12").with("status", "DRAFT"))
                        .problems())
                .isEmpty();
    }

    @Test
    void candidatesStillRejectAMalformedId() throws Exception {
        assertThat(messages(parseCandidate(VALID.with("id", "PB-zzbadword-1").with("status", "DRAFT"))))
                .containsExactly("id must look like <SOURCE>-<lang>-<number>");
    }

    @Test
    void candidatesMayLeaveTheTargetGroupEmpty() throws Exception {
        assertThat(parseCandidate(VALID.with("category", "HATE_SPEECH").with("status", "DRAFT"))
                        .problems())
                .isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACTIVE", "RETIRED"})
    void candidatesMustBeDraft(String status) throws Exception {
        assertThat(messages(parseCandidate(VALID.with("status", status))))
                .containsExactly("candidate rows must have status DRAFT");
    }

    @Test
    void candidatesStillFollowTheFuzzyRules() throws Exception {
        assertThat(messages(parseCandidate(SEVERE_LONG
                        .with("term", "zzslr")
                        .with("status", "DRAFT")
                        .with("fuzzy_tolerance", "1"))))
                .containsExactly("fuzzy_tolerance 1 needs every spelling to be at least 6 code points");
    }

    // --- values and output

    @Test
    void entriesNeverPrintTheirTerm() throws Exception {
        LexiconEntry entry = parse(VALID).entries().getFirst();

        assertThat(entry.toString()).isEqualTo("LexiconEntry[id=LEX-zz-0001]");
    }

    @Test
    void entriesCopyTheirLists() throws Exception {
        List<String> languages = new java.util.ArrayList<>(List.of("en"));
        LexiconEntry entry = new LexiconEntry(
                "LEX-zz-0001",
                "zzbadword",
                List.of(),
                languages,
                Category.PROFANITY,
                Optional.empty(),
                Severity.HIGH,
                MatchMode.WHOLE_WORD,
                0,
                List.of(),
                EntryStatus.ACTIVE,
                "synthetic fixture",
                "");
        languages.add("af");

        assertThat(entry.languages()).containsExactly("en");
    }
}
