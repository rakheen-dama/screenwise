package za.co.screenwise.app.lexicon;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.bootstrap.DefaultBootstrapContext;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.mock.env.MockEnvironment;
import za.co.screenwise.app.platform.TestProfileGuard;
import za.co.screenwise.core.data.DataProblem;
import za.co.screenwise.core.data.DataValidationException;

class DataImportCommandTest {

    private final List<String> reported = new ArrayList<>();
    private final List<String> refused = new ArrayList<>();
    private final List<String> calls = new ArrayList<>();

    private static final ImportReport REPORT = new ImportReport(
            false,
            4,
            "ab".repeat(32),
            new TreeMap<>(Map.of("PROFANITY", 1)),
            new TreeMap<>(Map.of("en", 1)),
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

    private DataImportCommand.Importer recording() {
        return (root, dryRun, origin) -> {
            calls.add(root + (dryRun ? " dry " : " ") + origin.operator() + " "
                    + origin.revision().orElse("-"));
            return REPORT;
        };
    }

    private static DataImportCommand.Importer throwing(RuntimeException error) {
        return (root, dryRun, origin) -> {
            throw error;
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
    void aSuccessfulImportReportsAndExitsZero() {
        int code = execute(recording(), "--screenwise.import=/data", "--operator=jdoe", "--revision=0123abcd");

        assertThat(code).isZero();
        assertThat(calls).containsExactly(Path.of("/data") + " jdoe 0123abcd");
        assertThat(out()).contains("Imported as lexicon version 5", "by category: PROFANITY 1");
        assertThat(refused).isEmpty();
    }

    @Test
    void aRealImportNeedsTheRevisionItCameFrom() {
        int code = execute(recording(), "--screenwise.import=/data", "--operator=jdoe");

        assertThat(code).isEqualTo(DataImportCommand.CANNOT_RUN);
        assertThat(calls).isEmpty();
        assertThat(err()).contains("--revision");
    }

    @Test
    void dryRunIsPassedThroughAndTheRevisionIsOptionalThere() {
        execute(recording(), "--screenwise.import=/data", "--operator=jdoe", "--dry-run");

        assertThat(calls).containsExactly(Path.of("/data") + " dry jdoe -");
    }

    @Test
    void aMissingPathOrOperatorIsAUsageErrorAndNothingRuns() {
        assertThat(execute(recording(), "--screenwise.import=", "--operator=jdoe"))
                .isEqualTo(DataImportCommand.CANNOT_RUN);
        assertThat(execute(recording(), "--screenwise.import=/data")).isEqualTo(DataImportCommand.CANNOT_RUN);

        assertThat(calls).isEmpty();
        assertThat(err()).contains("usage: ", "--operator=<name>");
    }

    @Test
    void aMalformedOperatorOrRevisionIsRefusedBeforeAnythingRuns() {
        assertThat(execute(recording(), "--screenwise.import=/data", "--operator=j doe"))
                .isEqualTo(DataImportCommand.CANNOT_RUN);
        assertThat(execute(recording(), "--screenwise.import=/data", "--operator=jdoe", "--revision=main"))
                .isEqualTo(DataImportCommand.CANNOT_RUN);

        assertThat(calls).isEmpty();
        assertThat(err()).contains("operator must be", "revision must be a git commit id");
    }

    @Test
    void invalidDataExitsOneListingTheProblems() {
        DataProblem problem =
                new DataProblem("lexicon/en.csv", 4, Optional.of("LEX-en-0007"), "severity must be one of NONE, LOW");

        int code = execute(
                throwing(new DataValidationException(List.of(problem))),
                "--screenwise.import=/data",
                "--operator=jdoe",
                "--revision=0123abcd");

        assertThat(code).isEqualTo(DataImportCommand.REFUSED);
        assertThat(err()).contains("lexicon/en.csv:4: [LEX-en-0007] severity must be one of", "nothing was written");
    }

    @Test
    void aRefusalExitsOneNamingTheIds() {
        int code = execute(
                throwing(new ImportRefusedException("not the importer's", List.of("LEX-en-0007"))),
                "--screenwise.import=/data",
                "--operator=jdoe",
                "--revision=0123abcd");

        assertThat(code).isEqualTo(DataImportCommand.REFUSED);
        assertThat(err()).contains("LEX-en-0007");
    }

    @Test
    void aRootThatIsNotADirectoryExitsTwoWithTheReason() {
        int code = execute(
                throwing(new ImportRootException()),
                "--screenwise.import=/nowhere",
                "--operator=jdoe",
                "--revision=0123abcd");

        assertThat(code).isEqualTo(DataImportCommand.CANNOT_RUN);
        assertThat(err()).contains("the data root is not a directory");
    }

    @Test
    void anythingElseExitsTwoNamingOnlyTheExceptionClassesAndSqlState() {
        SQLException driver = new SQLException("Batch entry 0 insert ... ('zzbadword') was aborted", "23514");
        int code = execute(
                throwing(new IllegalStateException("Failing row contains (zzbadword)", driver)),
                "--screenwise.import=/data",
                "--operator=jdoe",
                "--revision=0123abcd");

        assertThat(code).isEqualTo(DataImportCommand.CANNOT_RUN);
        assertThat(err())
                .contains("java.lang.IllegalStateException <- java.sql.SQLException (SQL state 23514)")
                .doesNotContain("zzbadword");
    }

    @Test
    void theE2eProfileOutsideProfTestIsRefusedBeforeAnyBeanExists() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("e2e");
        ApplicationEnvironmentPreparedEvent prepared = new ApplicationEnvironmentPreparedEvent(
                new DefaultBootstrapContext(), new SpringApplication(), new String[0], environment);

        assertThatThrownBy(() -> new DataImportCommand.ProfileCheck().onApplicationEvent(prepared))
                .isInstanceOf(TestProfileGuard.Violation.class);

        int code = execute(
                throwing(new TestProfileGuard.Violation("the e2e profile is active outside the prof-test stack")),
                "--screenwise.import=/data",
                "--operator=jdoe",
                "--revision=0123abcd");
        assertThat(code).isEqualTo(DataImportCommand.CANNOT_RUN);
        assertThat(err()).contains("outside the prof-test stack");
    }
}
