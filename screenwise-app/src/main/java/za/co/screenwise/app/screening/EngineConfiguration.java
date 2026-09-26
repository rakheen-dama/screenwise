package za.co.screenwise.app.screening;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import za.co.screenwise.app.lexicon.SeedImport;
import za.co.screenwise.app.lexicon.SnapshotSource;
import za.co.screenwise.core.ScreeningEngine;

/**
 * Start-up order for the engine: seed the database if configured, then load the first snapshot.
 * Either failing stops the application: an instance must never serve without valid data.
 */
@Configuration(proxyBeanMethods = false)
class EngineConfiguration {

    // The e2e guard runs before the seed can write anything, whatever order beans are created in.
    @Bean
    @DependsOn("testProfileGuard")
    SnapshotReloader snapshotReloader(SeedImport seed, SnapshotSource source, Clock clock, MeterRegistry meters) {
        seed.runIfConfigured();
        return SnapshotReloader.loadInitial(source, clock, meters);
    }

    @Bean
    ScreeningEngine screeningEngine(SnapshotReloader reloader) {
        return reloader.engine();
    }
}
