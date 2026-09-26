package za.co.screenwise.app.lexicon;

import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * The {@code e2e} start-up seed: when {@code screenwise.seed.path} is set, imports that data root
 * with {@link DataImport} before the first snapshot loads, as actor {@code seed}, which may import rows marked unreviewed. Test
 * stacks only: a seed path outside the {@code e2e} profile stops start-up rather than being honoured
 * or silently ignored (the environment variable binds in any profile); elsewhere data arrives through
 * the import command (docs/runbook/import.md). Any problem stops start-up before anything is
 * written. Idempotent, so a restart over the same files records no new version.
 */
@Component
public final class SeedImport {

    private static final Logger log = LoggerFactory.getLogger(SeedImport.class);

    static final String PROFILE = "e2e";

    private final SeedProperties properties;
    private final DataImport dataImport;
    private final Environment environment;

    SeedImport(SeedProperties properties, DataImport dataImport, Environment environment) {
        this.properties = properties;
        this.dataImport = dataImport;
        this.environment = environment;
    }

    /**
     * Imports the configured data root, if one is configured.
     *
     * @throws za.co.screenwise.core.data.DataValidationException if any file breaks a rule; nothing is written
     * @throws IllegalStateException if a path is set outside the {@code e2e} profile
     * @throws ImportRootException if the path is not a directory
     */
    public void runIfConfigured() {
        String path = properties.path();
        if (path == null || path.isBlank()) {
            return;
        }
        if (!environment.matchesProfiles(PROFILE)) {
            throw new IllegalStateException("screenwise.seed.path is set but the e2e profile is not active");
        }
        ImportReport report = dataImport.run(Path.of(path), false, DataImport.Caller.SEED, DataImport.Origin.seed());
        log.info("Seed: {}", String.join("; ", report.lines()));
    }
}
