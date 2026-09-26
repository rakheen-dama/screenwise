package za.co.screenwise.app.decision;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;

/** Builds every component of this feature that registers meters, for the app's metrics catalogue test. */
public final class DecisionMeters {

    private DecisionMeters() {}

    /** Registers this feature's meters on {@code meters}; nothing is started. */
    public static void registerAll(MeterRegistry meters) {
        Clock clock = Clock.systemUTC();
        new DecisionWriter(new FakeDecisionRepository(), new DecisionWriterProperties(10, 10), meters, clock);
        new PartitionMaintenance(new FakeDecisionRepository(), meters, clock);
        new RetentionJob(new RetentionProperties(false, null, 500, null), new FakeRetentionStore(), meters, clock);
    }
}
