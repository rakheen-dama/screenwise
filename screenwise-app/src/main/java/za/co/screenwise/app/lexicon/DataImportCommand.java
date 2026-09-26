package za.co.screenwise.app.lexicon;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.ConfigurableApplicationContext;
import za.co.screenwise.app.platform.TestProfileGuard;
import za.co.screenwise.core.data.DataValidationException;

/**
 * The import as a command-line mode of the application jar (docs/runbook/import.md):
 *
 * <pre>
 * java -jar screenwise-app.jar --screenwise.import=&lt;data root&gt; --operator=&lt;name&gt;
 *     --revision=&lt;git commit&gt; [--dry-run]
 * </pre>
 *
 * <p>Starts only what an import needs ({@link ImportContext}: the database, no web server, engine,
 * listener, writer, migrations or scheduled jobs), runs {@link DataImport} as actor
 * {@code import}, prints the {@link ImportReport} and exits:
 *
 * <ul>
 *   <li>{@value #OK}: imported, or nothing to change;
 *   <li>{@value #REFUSED}: the data was refused (a validation problem, an unreviewed row or a row the
 *       importer did not create); nothing was written;
 *   <li>{@value #CANNOT_RUN}: the import could not run (arguments, the data root, the profile, the
 *       database).
 * </ul>
 *
 * <p>The revision may be left out of a dry run only. The operator and revision go on the audit row with a digest of the files, so the row leads back
 * to the reviewed data PR that approved them. The {@code e2e} profile is refused outside prof-test
 * before anything starts ({@link TestProfileGuard}), as it is for the service.
 *
 * <p>The report and any refusal go to the log (logger {@value #OUTPUT}, INFO and ERROR), so a run as
 * a job lands in the same pipeline as the service, in the same format. They name files, lines, ids,
 * constants and counts, never a term. An unexpected error is reported by its chain of exception
 * classes and SQL state only, since a driver's message can quote a row.
 */
public final class DataImportCommand {

    /** The logger the report is written to; INFO even though the rest of an import logs at WARN. */
    static final String OUTPUT = "screenwise.import";

    static final String IMPORT = "--screenwise.import=";
    static final String OPERATOR = "--operator=";
    static final String REVISION = "--revision=";
    static final String DRY_RUN = "--dry-run";
    static final int OK = 0;
    static final int REFUSED = 1;
    static final int CANNOT_RUN = 2;

    private static final String USAGE = "usage: java -jar screenwise-app.jar " + IMPORT + "<data root> " + OPERATOR
            + "<name> " + REVISION + "<git commit> [" + DRY_RUN + "]  (the revision is optional for a dry run)";

    /** Runs one import; {@link #run(String[])} starts the database for it. */
    @FunctionalInterface
    interface Importer {
        ImportReport run(Path root, boolean dryRun, DataImport.Origin origin);
    }

    /** Where the command reports: the {@value #OUTPUT} logger, or a list in tests. */
    interface Output {
        void report(String line);

        void refusal(String line);
    }

    private static final class LogOutput implements Output {

        private final Logger output = LoggerFactory.getLogger(OUTPUT);

        @Override
        public void report(String line) {
            output.info(line);
        }

        @Override
        public void refusal(String line) {
            output.error(line);
        }
    }

    /**
     * Refuses the {@code e2e} profile outside prof-test as soon as the environment is ready: before
     * any bean exists and before the database is touched.
     */
    static final class ProfileCheck implements ApplicationListener<ApplicationEnvironmentPreparedEvent> {
        @Override
        public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
            TestProfileGuard.check(event.getEnvironment());
        }
    }

    private DataImportCommand() {}

    /** True when the arguments ask for an import rather than the service. */
    public static boolean requested(String[] args) {
        return Arrays.stream(args).anyMatch(arg -> arg.startsWith(IMPORT));
    }

    /**
     * Runs the import the arguments describe. The other arguments reach Spring as usual, so
     * {@code --spring.datasource.url=...} works as it does for the service.
     *
     * @return the process exit code
     */
    public static int run(String[] args) {
        return execute(
                args,
                (root, dryRun, origin) -> {
                    try (ConfigurableApplicationContext context = new SpringApplicationBuilder(ImportContext.class)
                            .web(WebApplicationType.NONE)
                            .bannerMode(Banner.Mode.OFF)
                            .logStartupInfo(false)
                            .listeners(new ProfileCheck())
                            // Default properties rank lowest, so an operator can still turn logging up.
                            .properties("logging.level.root=WARN", "logging.level." + OUTPUT + "=INFO")
                            .run(args)) {
                        return context.getBean(DataImport.class).run(root, dryRun, DataImport.Caller.COMMAND, origin);
                    }
                },
                new LogOutput());
    }

    static int execute(String[] args, Importer importer, Output output) {
        Optional<String> root = value(args, IMPORT);
        Optional<String> operator = value(args, OPERATOR);
        if (root.isEmpty() || operator.isEmpty()) {
            output.refusal(USAGE);
            return CANNOT_RUN;
        }
        Path path;
        DataImport.Origin origin;
        try {
            path = Path.of(root.get());
            origin = new DataImport.Origin(operator.get(), value(args, REVISION));
        } catch (InvalidPathException e) {
            output.refusal("Import could not run: the data root is not a valid path");
            return CANNOT_RUN;
        } catch (IllegalArgumentException e) {
            // Origin's own messages, about the operator or revision argument.
            output.refusal("Import could not run: " + e.getMessage());
            return CANNOT_RUN;
        }
        boolean dryRun = Arrays.asList(args).contains(DRY_RUN);
        if (!dryRun && origin.revision().isEmpty()) {
            // The audit row must lead back to the reviewed commit (docs/standards/security.md).
            output.refusal("Import could not run: give the commit the data root was checked out at, " + REVISION
                    + "<git commit>");
            return CANNOT_RUN;
        }
        try {
            importer.run(path, dryRun, origin).lines().forEach(output::report);
            return OK;
        } catch (DataValidationException e) {
            // A problem names file, line, id, column and rule, never a value (DataProblem).
            e.problems().forEach(problem -> output.refusal(problem.toString()));
            output.refusal("Import refused: " + e.problems().size() + " data problem(s); nothing was written.");
            return REFUSED;
        } catch (ImportRefusedException e) {
            output.refusal("Import refused: " + e.getMessage());
            return REFUSED;
        } catch (ImportRootException | TestProfileGuard.Violation e) {
            output.refusal("Import could not run: " + e.getMessage());
            return CANNOT_RUN;
        } catch (RuntimeException e) {
            output.refusal("Import could not run: " + describe(e));
            return CANNOT_RUN;
        }
    }

    private static Optional<String> value(String[] args, String prefix) {
        return Arrays.stream(args)
                .filter(arg -> arg.startsWith(prefix))
                .map(arg -> arg.substring(prefix.length()))
                .filter(value -> !value.isBlank())
                .findFirst();
    }

    /**
     * The exception classes from outermost to root cause, with the SQL state where there is one.
     * Never a message: a driver's can quote the row it failed on.
     */
    static String describe(Throwable error) {
        List<String> chain = new ArrayList<>();
        for (Throwable cause = error; cause != null && chain.size() < 10; cause = cause.getCause()) {
            String name = cause.getClass().getName();
            if (cause instanceof SQLException sql && sql.getSQLState() != null) {
                name += " (SQL state " + sql.getSQLState() + ")";
            }
            chain.add(name);
        }
        return String.join(" <- ", chain);
    }
}
