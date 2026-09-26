package za.co.screenwise.app.lexicon;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import za.co.screenwise.core.data.DataValidationException;

/**
 * The import as a command-line mode of the application jar (docs/runbook/import.md):
 *
 * <pre>java -jar screenwise-app.jar --screenwise.import=&lt;data root&gt; [--dry-run]</pre>
 *
 * <p>Starts only what an import needs ({@link ImportContext}: the database, no web server, engine,
 * listener, writer, migrations or scheduled jobs), runs {@link DataImport} as actor
 * {@value DataImport#COMMAND}, prints the {@link ImportReport} and exits:
 *
 * <ul>
 *   <li>{@value #OK}: imported, or nothing to change;
 *   <li>{@value #REFUSED}: the data was refused (a validation problem or a row the importer did not
 *       create); nothing was written;
 *   <li>{@value #CANNOT_RUN}: the import could not run (arguments, the data root, the database).
 * </ul>
 *
 * <p>The report and any refusal go to the log (logger {@value #OUTPUT}, INFO and ERROR), so a run as
 * a job lands in the same pipeline as the service, in the same format. They name files, lines, ids,
 * constants and counts, never a term; an unexpected error is reported by exception class, since a
 * driver's message can quote a row.
 */
public final class DataImportCommand {

    private static final Logger log = LoggerFactory.getLogger(DataImportCommand.class);

    /** The logger the report is written to; INFO even though the rest of an import logs at WARN. */
    static final String OUTPUT = "screenwise.import";

    static final String IMPORT = "--screenwise.import=";
    static final String DRY_RUN = "--dry-run";
    static final int OK = 0;
    static final int REFUSED = 1;
    static final int CANNOT_RUN = 2;

    private static final String USAGE =
            "usage: java -jar screenwise-app.jar " + IMPORT + "<data root> [" + DRY_RUN + "]";

    /** Runs one import; {@link #run(String[])} starts the database for it. */
    @FunctionalInterface
    interface Importer {
        ImportReport run(Path root, boolean dryRun);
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
                (root, dryRun) -> {
                    try (ConfigurableApplicationContext context = new SpringApplicationBuilder(ImportContext.class)
                            .web(WebApplicationType.NONE)
                            .bannerMode(Banner.Mode.OFF)
                            .logStartupInfo(false)
                            // Default properties rank lowest, so an operator can still turn logging up.
                            .properties("logging.level.root=WARN", "logging.level." + OUTPUT + "=INFO")
                            .run(args)) {
                        return context.getBean(DataImport.class).run(root, dryRun, DataImport.COMMAND);
                    }
                },
                new LogOutput());
    }

    static int execute(String[] args, Importer importer, Output output) {
        Optional<Path> root = Arrays.stream(args)
                .filter(arg -> arg.startsWith(IMPORT))
                .map(arg -> arg.substring(IMPORT.length()))
                .filter(path -> !path.isBlank())
                .map(Path::of)
                .findFirst();
        if (root.isEmpty()) {
            output.refusal(USAGE);
            return CANNOT_RUN;
        }
        boolean dryRun = Arrays.asList(args).contains(DRY_RUN);
        try {
            importer.run(root.get(), dryRun).lines().forEach(output::report);
            return OK;
        } catch (DataValidationException e) {
            // A problem names file, line, id, column and rule, never a value (DataProblem).
            e.problems().forEach(problem -> output.refusal(problem.toString()));
            output.refusal("Import refused: " + e.problems().size() + " data problem(s); nothing was written.");
            return REFUSED;
        } catch (ImportRefusedException e) {
            output.refusal("Import refused: " + e.getMessage());
            return REFUSED;
        } catch (IllegalArgumentException e) {
            // Our own messages: the root is not a directory.
            output.refusal("Import could not run: " + e.getMessage());
            return CANNOT_RUN;
        } catch (RuntimeException e) {
            output.refusal("Import could not run: " + e.getClass().getName()
                    + " (details at DEBUG: --logging.level.za.co.screenwise=DEBUG)");
            log.debug("Import failed", e);
            return CANNOT_RUN;
        }
    }
}
