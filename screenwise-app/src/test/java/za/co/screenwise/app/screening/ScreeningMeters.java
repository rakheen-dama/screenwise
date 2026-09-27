package za.co.screenwise.app.screening;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Random;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import za.co.screenwise.app.lexicon.SnapshotData;
import za.co.screenwise.app.lexicon.SnapshotSource;
import za.co.screenwise.app.lexicon.SnapshotVersion;
import za.co.screenwise.app.platform.Backoff;
import za.co.screenwise.core.policy.PolicyProfile;

/** Builds every component of this feature that registers meters, for the app's metrics catalogue test. */
public final class ScreeningMeters {

    private ScreeningMeters() {}

    /** Registers this feature's meters on {@code meters}; nothing is started or connected. */
    public static void registerAll(MeterRegistry meters) {
        new ScreeningMetrics(meters);
        new ResultCache(new ResultCacheProperties(10, Duration.ofMinutes(1)), meters);
        SnapshotReloader.loadInitial(new EmptySource(), Clock.systemUTC(), meters);
        new VersionListener(
                new SimpleDriverDataSource(),
                new Backoff(Duration.ofSeconds(1), Duration.ofSeconds(2), new Random(1)),
                Duration.ofMinutes(1),
                () -> {},
                meters);
    }

    private static final class EmptySource implements SnapshotSource {
        @Override
        public SnapshotVersion currentVersion() {
            return load().version();
        }

        @Override
        public SnapshotData load() {
            return new SnapshotData(1, List.of(), List.of(), List.of(), PolicyProfile.builtIn());
        }
    }
}
