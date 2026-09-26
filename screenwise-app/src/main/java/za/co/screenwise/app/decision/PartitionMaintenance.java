package za.co.screenwise.app.decision;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Creates this month's and next month's {@code decision} partitions on a schedule, so an instance
 * that runs across a month boundary still has somewhere to write. {@link DecisionWriter} does the
 * same at start-up. There is no DEFAULT partition (docs/design/10-data-model.md): a missing month
 * fails the writer's batch loudly instead of hiding rows that must later be moved by hand.
 *
 * <p>Daily is plenty: next month always exists, so every run has to fail for about a month before a
 * write does. A failure is counted as {@code screenwise.partitions.failures} and retried on the
 * next run. Safe on several instances at once: the SQL function tolerates a concurrent create.
 */
@Component
class PartitionMaintenance {

    private static final Logger log = LoggerFactory.getLogger(PartitionMaintenance.class);

    private final DecisionRepository repository;
    private final Clock clock;
    private final Counter failures;

    PartitionMaintenance(DecisionRepository repository, MeterRegistry meters, Clock clock) {
        this.repository = repository;
        this.clock = clock;
        this.failures = meters.counter("screenwise.partitions.failures");
    }

    /** Ensures the partitions for today (UTC) and next month. Never throws. */
    @Scheduled(cron = "${screenwise.decisions.partition-schedule}", zone = "UTC")
    void run() {
        LocalDate today = LocalDate.now(clock);
        try {
            repository.ensurePartitions(today);
        } catch (RuntimeException e) {
            failures.increment();
            log.warn(
                    "Decision partitions for {} not ensured: {}",
                    today,
                    e.getClass().getName());
        }
    }
}
