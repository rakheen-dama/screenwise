package za.co.screenwise.app.lexicon;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.data.DataProblem;
import za.co.screenwise.core.data.DataValidationException;

class DataImportCommandTest {

    private final List<String> reported = new ArrayList<>();
    private final List<String> refused = new ArrayList<>();
    private final List<String> calls = new ArrayList<>();

    private static final ImportReport REPORT = new ImportReport(
            false,
            new TreeMap<>(java.util.Map.of("PROFANITY", 1)),
            new TreeMap<>(java.util.Map.of("en", 1)),
            new TreeMap<>(),
            new TreeMap<>(),
            new ImportReport.Changes(1, 0, 0),
            new ImportReport.Changes(0, 0, 0),
            new ImportReport.Changes(0, 0, 0),
            OptionalLong.of(5));

    private int execute(DataImportCommand.Importer importer, String... args) {
        return DataImportCommand.execute(args, importer, new DataImportCommand.Output() {
            @Override
            public void report(String line) {
                reported.add(line);
            }

            @Override
            public void refusal(String line) {
                refused.add(line);
            }
        });
    }

    private DataImportCommand.Importer recording(ImportReport report) {
        return (root, dryRun) -> {
            calls.add(root + (dryRun ? " dry" : ""));
            return report;
        };
    }

    private String out() {
        return String.join("\n", reported);
    }

    private String err() {
        return String.join("\n", refused);
    }

    @Test
    void theCommandIsRequestedOnlyByItsArgument() {
        assertThat(DataImportCommand.requested(new String[] {"--screenwise.import=/data"}))
                .isTrue();
        assertThat(DataImportCommand.requested(new String[] {"--server.port=8080", "--screenwise.import=/data"}))
                .isTrue();
        assertThat(DataImportCommand.requested(new String[] {})).isFalse();
        assertThat(DataImportCommand.requested(new String[] {"--screenwise.seed.path=/seed"}))
                .isFalse();
    }

    @Test
    void aSuccessfulImportPrintsTheReportAndExitsZero() {
        int code = execute(recording(REPORT), "--screenwise.import=/data");

        assertThat(code).isZero();
        assertThat(calls).containsExactly(Path.of("/data").toString());
        assertThat(out()).contains("Imported as lexicon version 5", "by category: PROFANITY 1");
        assertThat(err()).isEmpty();
    }

    @Test
    void dryRunIsPassedThrough() {
        execute(recording(REPORT), "--screenwise.import=/data", "--dry-run");

        assertThat(calls).containsExactly(Path.of("/data") + " dry");
    }

    @Test
    void aMissingPathIsAUsageErrorAndNothingRuns() {
        int code = execute(recording(REPORT), "--screenwise.import=", "--dry-run");

        assertThat(code).isEqualTo(DataImportCommand.CANNOT_RUN);
        assertThat(calls).isEmpty();
        assertThat(err()).contains("usage: ");
    }

    @Test
    void invalidDataExitsOneListingTheProblems() {
        DataProblem problem = new DataProblem(
                "lexicon/en.csv", 4, java.util.Optional.of("LEX-en-0007"), "severity must be one of NONE, LOW");

        int code = execute(
                (root, dryRun) -> {
                    throw new DataValidationException(List.of(problem));
                },
                "--screenwise.import=/data");

        assertThat(code).isEqualTo(DataImportCommand.REFUSED);
        assertThat(err()).contains("lexicon/en.csv:4: [LEX-en-0007] severity must be one of", "nothing was written");
    }

    @Test
    void anOwnershipRefusalExitsOneNamingTheIds() {
        int code = execute(
                (root, dryRun) -> {
                    throw new ImportRefusedException("not the importer's", List.of("LEX-en-0007"));
                },
                "--screenwise.import=/data");

        assertThat(code).isEqualTo(DataImportCommand.REFUSED);
        assertThat(err()).contains("LEX-en-0007");
    }

    @Test
    void anythingElseExitsTwoNamingOnlyTheExceptionClass() {
        int code = execute(
                (root, dryRun) -> {
                    throw new IllegalStateException("Failing row contains (zzbadword)");
                },
                "--screenwise.import=/data");

        assertThat(code).isEqualTo(DataImportCommand.CANNOT_RUN);
        assertThat(err()).contains(IllegalStateException.class.getName()).doesNotContain("zzbadword");
    }

    @Test
    void aRootThatIsNotADirectoryExitsTwoWithTheReason() {
        int code = execute(
                (root, dryRun) -> {
                    throw new IllegalArgumentException("the data root is not a directory");
                },
                "--screenwise.import=/nowhere");

        assertThat(code).isEqualTo(DataImportCommand.CANNOT_RUN);
        assertThat(err()).contains("the data root is not a directory");
    }
}
