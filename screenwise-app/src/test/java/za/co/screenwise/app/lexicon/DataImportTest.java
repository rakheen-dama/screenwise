package za.co.screenwise.app.lexicon;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import za.co.screenwise.app.lexicon.ImportRows.LexiconRow;
import za.co.screenwise.core.data.DataValidationException;
import za.co.screenwise.core.data.LanguageTag;
import za.co.screenwise.core.data.LexiconLoader;

class DataImportTest {

    // The synthetic example files, the same ones prof-test seeds from.
    private static final Path EXAMPLES = Path.of("../data/examples");

    /** Every piece of text in the example files that is not an id, a code or a count. */
    private static final List<String> TEXT = List.of(
            "zzbadword",
            "zzbadwerd",
            "zzslurlongterm",
            "zzmild",
            "zzroot",
            "lime",
            "zzbrand",
            "zzagency",
            "grants",
            "fan club",
            "stokvel",
            "society",
            "runners",
            "riverbank",
            "synthetic fixture");

    private static final DataImport.Origin ORIGIN = new DataImport.Origin("jdoe", Optional.of("0123abcd"));

    @TempDir
    Path root;

    private final FakeImportStore store = new FakeImportStore();
    private final DataImport dataImport = new DataImport(store);

    @BeforeEach
    void copyExamples() throws IOException {
        Path examples = Files.createDirectories(root.resolve("examples"));
        try (Stream<Path> files = Files.list(EXAMPLES)) {
            for (Path file : files.toList()) {
                Files.copy(file, examples.resolve(file.getFileName()));
            }
        }
    }

    private ImportReport run() {
        return dataImport.run(root, false, DataImport.Caller.COMMAND, ORIGIN);
    }

    private void append(String file, String line) throws IOException {
        Path path = root.resolve("examples").resolve(file);
        Files.writeString(path, Files.readString(path, StandardCharsets.UTF_8) + line + "\n", StandardCharsets.UTF_8);
    }

    private void replace(String file, String from, String to) throws IOException {
        Path path = root.resolve("examples").resolve(file);
        String text = Files.readString(path, StandardCharsets.UTF_8);
        assertThat(text).contains(from);
        Files.writeString(path, text.replace(from, to), StandardCharsets.UTF_8);
    }

    @Test
    void theFirstImportWritesEveryActiveRowWithTheImporterProvenanceAndBumpsTheVersionOnce() {
        ImportReport report = run();

        assertThat(store.lexicon)
                .containsOnlyKeys(
                        "LEX-zz-0001",
                        "LEX-zz-0002",
                        "LEX-zz-0003",
                        "LEX-zz-0004",
                        "LEX-zz-0005",
                        "LEX-zz-0006",
                        "LEX-all-0001");
        assertThat(store.lexicon.values()).extracting(LexiconRow::provenance).containsOnly("import:synthetic fixture");
        assertThat(store.lexicon)
                .extractingByKey("LEX-zz-0001")
                .extracting(LexiconRow::allowPhrases)
                .isEqualTo(List.of("zzbadword lime"));
        assertThat(store.restrictedNames).containsOnlyKeys("RN-0001", "RN-0002");
        assertThat(store.tokens).hasSize(7);
        assertThat(store.versions).singleElement().satisfies(version -> {
            assertThat(version.actor()).isEqualTo("import");
            assertThat(version.summary())
                    .isEqualTo("import: 7 lexicon entries (7 new, 0 changed), 2 restricted names (2 new, 0 changed), "
                            + "7 vocabulary tokens (7 new, 0 changed)");
        });
        assertThat(report.version()).hasValue(2);
        assertThat(report.lexicon()).isEqualTo(new ImportReport.Changes(7, 0, 0));
    }

    @Test
    void importingTheSameFilesAgainWritesNothingAndBumpsNoVersion() {
        run();
        int writes = store.writes.size();

        ImportReport again = run();

        assertThat(store.writes).hasSize(writes);
        assertThat(store.versions).hasSize(1);
        assertThat(again.version()).isEmpty();
        assertThat(again.lexicon()).isEqualTo(new ImportReport.Changes(0, 0, 7));
        assertThat(again.restrictedNames()).isEqualTo(new ImportReport.Changes(0, 0, 2));
        assertThat(again.tokens()).isEqualTo(new ImportReport.Changes(0, 0, 7));
        assertThat(again.lines()).first().asString().contains("nothing changed");
    }

    @Test
    void aChangedEntryIsTheOnlyRowWrittenAndBumpsTheVersionOnce() throws IOException {
        run();
        store.writes.clear();
        replace("lexicon-synthetic.csv", "mild colloquialism", "mild colloquialism (reviewed)");

        ImportReport report = run();

        assertThat(store.writes).extracting(Object::toString).containsExactly("LexiconRow[LEX-zz-0003]");
        assertThat(store.versions).hasSize(2);
        assertThat(report.lexicon()).isEqualTo(new ImportReport.Changes(0, 1, 6));
        assertThat(report.version()).hasValue(3);
    }

    @Test
    void anAllowPhraseARestrictedNameAndATokenEachCountAsAChange() throws IOException {
        run();
        store.writes.clear();
        replace("lexicon-synthetic.csv", "zzbadword lime", "zzbadword lime|zzbadword lemon");
        replace("restricted-names-synthetic.csv", "2027-01-01,ACTIVE\nRN-0002", "2027-06-01,ACTIVE\nRN-0002");
        append("benign-vocab-synthetic.txt", "gathering");

        ImportReport report = run();

        assertThat(store.writes)
                .extracting(Object::toString)
                .containsExactlyInAnyOrder(
                        "LexiconRow[LEX-zz-0001]", "RestrictedRow[RN-0001]", "TokenRow[WORD, synthetic fixture]");
        assertThat(report.restrictedNames()).isEqualTo(new ImportReport.Changes(0, 1, 1));
        assertThat(report.tokens()).isEqualTo(new ImportReport.Changes(1, 0, 7));
        assertThat(store.versions).hasSize(2);
    }

    @Test
    void rowsThatAreNotActiveAreNeverImported() throws IOException {
        append(
                "lexicon-synthetic.csv",
                "LEX-zz-0009,zzdraftterm,,en,PROFANITY,,HIGH,WHOLE_WORD,0,,DRAFT,synthetic fixture,not yet approved");
        append(
                "lexicon-synthetic.csv",
                "LEX-zz-0010,zzretiredterm,,en,PROFANITY,,HIGH,WHOLE_WORD,0,,RETIRED,synthetic fixture,withdrawn");

        run();

        assertThat(store.lexicon).doesNotContainKeys("LEX-zz-0009", "LEX-zz-0010");
        assertThat(store.lexicon.values()).extracting(LexiconRow::status).containsOnly("ACTIVE");
    }

    @Test
    void anEntryTheImporterDidNotCreateFailsTheImportNamingItsIdAndNothingIsWritten() {
        LexiconRow console = new LexiconRow(
                "LEX-zz-0002",
                "zzconsoleterm",
                List.of(),
                List.of("en"),
                "PROFANITY",
                null,
                "HIGH",
                "WHOLE_WORD",
                0,
                "ACTIVE",
                "console:editor",
                "",
                List.of());
        store.lexicon.put(console.id(), console);

        assertThatThrownBy(this::run).isInstanceOfSatisfying(ImportRefusedException.class, refused -> {
            assertThat(refused.ids()).containsExactly("LEX-zz-0002");
            assertThat(refused.getMessage()).contains("LEX-zz-0002").doesNotContain("zzconsoleterm");
        });
        assertThat(store.writes).isEmpty();
        assertThat(store.versions).isEmpty();
        assertThat(store.lexicon).containsOnlyKeys("LEX-zz-0002");
        assertThat(store.lexicon).containsEntry("LEX-zz-0002", console);
    }

    @Test
    void theAuditRowCarriesCountsAndIdsOnly() throws IOException {
        run();
        replace("lexicon-synthetic.csv", "mild colloquialism", "mild colloquialism (reviewed)");
        run();

        FakeImportStore.Version second = store.versions.get(1);
        assertThat(second.audit())
                .containsEntry("lexiconInserted", List.of())
                .containsEntry("lexiconUpdated", List.of("LEX-zz-0003"))
                .containsEntry("restrictedNamesInserted", List.of())
                .containsEntry("restrictedNamesUpdated", List.of())
                .containsEntry("tokensInserted", 0)
                .containsEntry("tokensUpdated", 0)
                .containsEntry("operator", "jdoe")
                .containsEntry("revision", "0123abcd")
                .hasEntrySatisfying(
                        "filesSha256", digest -> assertThat(digest).asString().matches("[0-9a-f]{64}"));
        assertThat(store.versions)
                .allSatisfy(version -> assertThat(version.audit().toString() + version.summary())
                        .doesNotContain(TEXT));
    }

    @Test
    void aDryRunWritesNothingAndPrintsCountsWithoutAnyText() {
        ImportReport report = dataImport.run(root, true, DataImport.Caller.COMMAND, ORIGIN);

        assertThat(store.writes).isEmpty();
        assertThat(store.versions).isEmpty();
        assertThat(report.dryRun()).isTrue();
        assertThat(report.lexicon()).isEqualTo(new ImportReport.Changes(7, 0, 0));
        assertThat(String.join("\n", report.lines()))
                .contains(
                        "Dry run", "PROFANITY 5", "HATE_SPEECH 1", "INSULT 1", "af 3", "en 3", "zu 1", "xh 1", "all 1")
                .contains("CLIENT_BRAND 1", "IMPERSONATION 1", "WORD 7")
                .doesNotContain(TEXT);
    }

    private static final String LEXICON_HEADER =
            "id,term,variants,languages,category,target_group,severity,match_mode,fuzzy_tolerance,allow_phrases,"
                    + "status,provenance,notes\n";

    @Test
    void theUniversalFileImportsItsRowsUnchanged() throws IOException {
        Files.createDirectories(root.resolve("lexicon"));
        Files.writeString(
                root.resolve("lexicon/all.csv"),
                LEXICON_HEADER + "LEX-all-0002,zzuniversal,,all,PROFANITY,,SEVERE,WHOLE_WORD,0,,ACTIVE,"
                        + "synthetic fixture,\n",
                StandardCharsets.UTF_8);

        run();

        assertThat(store.lexicon).extractingByKey("LEX-all-0002").satisfies(row -> {
            assertThat(row.languages()).containsExactly(LanguageTag.ALL);
            assertThat(row.allowPhrases()).isEmpty();
        });
    }

    @Test
    void aSpellingInTheUniversalFileAndALanguageFileStopsTheImport() throws IOException {
        Files.createDirectories(root.resolve("lexicon"));
        Files.writeString(
                root.resolve("lexicon/en.csv"),
                LEXICON_HEADER + "LEX-en-0001,zzeverywhere,,en,PROFANITY,,HIGH,WHOLE_WORD,0,,ACTIVE,"
                        + "synthetic fixture,\n",
                StandardCharsets.UTF_8);

        assertThatThrownBy(this::run)
                .isInstanceOf(DataValidationException.class)
                .hasMessageContaining("lexicon/en.csv:2: [LEX-en-0001] a spelling is also ACTIVE in universal entry"
                        + " LEX-all-0001");
        assertThat(store.transactions).isZero();
    }

    @Test
    void anInvalidFileStopsTheImportBeforeAnythingIsReadOrWritten() throws IOException {
        append(
                "lexicon-synthetic.csv",
                "LEX-zz-0001,duplicate,,en,PROFANITY,,HIGH,WHOLE_WORD,0,,ACTIVE,synthetic fixture,duplicate id");

        assertThatThrownBy(this::run)
                .isInstanceOf(DataValidationException.class)
                .hasMessageContaining("duplicate id");
        assertThat(store.transactions).isZero();
    }

    @Test
    void theCommandRefusesRowsMarkedUnreviewedNamingThemAndReadsNothing() throws IOException {
        replace(
                "lexicon-synthetic.csv",
                "ACTIVE,synthetic fixture,mild colloquialism",
                "ACTIVE,LLM draft (Claude) 2026-09-26 unreviewed,mild colloquialism");
        replace(
                "restricted-names-synthetic.csv",
                "synthetic fixture,engineering,2027-01-01,ACTIVE\nRN-0002",
                "synthetic fixture unreviewed,engineering,2027-01-01,ACTIVE\nRN-0002");
        replace("benign-vocab-synthetic.txt", "# source: synthetic fixture", "# source: synthetic fixture, Unreviewed");

        assertThatThrownBy(this::run).isInstanceOfSatisfying(ImportRefusedException.class, refused -> {
            assertThat(refused.ids()).containsExactly("LEX-zz-0003", "RN-0001", "examples/benign-vocab-synthetic.txt");
            assertThat(refused.getMessage()).contains("unreviewed").doesNotContain("zzmild", "zzbrand");
        });
        assertThat(store.transactions).isZero();
    }

    @Test
    void theE2eSeedMayImportUnreviewedRowsBecauseItRunsOnTestStacksOnly() throws IOException {
        replace(
                "lexicon-synthetic.csv",
                "ACTIVE,synthetic fixture,mild colloquialism",
                "ACTIVE,LLM draft (Claude) 2026-09-26 unreviewed,mild colloquialism");

        dataImport.run(root, false, DataImport.Caller.SEED, DataImport.Origin.seed());

        assertThat(store.lexicon).containsKey("LEX-zz-0003");
    }

    @Test
    void theReportAndAuditCarryTheSameDigestAndItChangesWithAnyFile() throws IOException {
        ImportReport first = run();
        assertThat(first.files()).isEqualTo(4);
        assertThat(first.lines()).contains("files: 4, sha256 " + first.digest());
        assertThat(store.versions.getFirst().audit()).containsEntry("filesSha256", first.digest());

        assertThat(run().digest()).isEqualTo(first.digest());
        Files.writeString(root.resolve("examples/NOTES.md"), "a note for curators\n", StandardCharsets.UTF_8);
        assertThat(run().digest()).isNotEqualTo(first.digest());
    }

    @Test
    void storedAllowPhrasesInAnotherOrderAreNotAChange() throws IOException {
        replace("lexicon-synthetic.csv", "zzbadword lime", "zzbadword lime|zzbadword apple");
        run();
        LexiconRow stored = Objects.requireNonNull(store.lexicon.get("LEX-zz-0001"));
        store.lexicon.put(
                stored.id(),
                new LexiconRow(
                        stored.id(),
                        stored.term(),
                        stored.variants(),
                        stored.languages(),
                        stored.category(),
                        stored.targetGroup(),
                        stored.severity(),
                        stored.matchMode(),
                        stored.fuzzyTolerance(),
                        stored.status(),
                        stored.provenance(),
                        stored.notes(),
                        List.of("zzbadword lime", "zzbadword apple")));

        assertThat(run().lexicon()).isEqualTo(new ImportReport.Changes(0, 0, 7));
    }

    @Test
    void aSymbolicLinkInTheRootIsAProblemAndIsNeverFollowed() throws IOException {
        Path outside = Files.writeString(root.resolveSibling(root.getFileName() + "-outside.txt"), "zzsecret");
        Files.createSymbolicLink(root.resolve("examples/benign-vocab-link.txt"), outside);

        assertThatThrownBy(this::run)
                .isInstanceOf(DataValidationException.class)
                .hasMessageContaining("examples/benign-vocab-link.txt")
                .hasMessageContaining("symbolic links are not read")
                .hasMessageNotContaining("zzsecret");
        assertThat(store.transactions).isZero();
        Files.delete(outside);
    }

    @Test
    void anUnrecognisedFileIsAProblem() throws IOException {
        Files.writeString(root.resolve("stray.txt"), "anything", StandardCharsets.UTF_8);

        assertThatThrownBy(this::run)
                .isInstanceOf(DataValidationException.class)
                .hasMessageContaining("stray.txt");
        assertThat(store.transactions).isZero();
    }

    @Test
    void candidatesAreValidatedButNotImported() throws IOException {
        Path candidates = Files.createDirectories(root.resolve("candidates"));
        Files.writeString(
                candidates.resolve("wordlist.csv"),
                String.join(",", LexiconLoader.COLUMNS) + "\n"
                        + "WL-zz-0001,zzcandidate,,en,PROFANITY,,LOW,WHOLE_WORD,0,,DRAFT,synthetic fixture,\n",
                StandardCharsets.UTF_8);

        run();

        assertThat(store.lexicon).doesNotContainKey("WL-zz-0001");
    }

    @Test
    void aPathThatIsNotADirectoryIsRefused() {
        assertThatThrownBy(() -> dataImport.run(root.resolve("missing"), false, DataImport.Caller.COMMAND, ORIGIN))
                .isInstanceOf(ImportRootException.class)
                .hasMessage("the data root is not a directory");
    }
}
