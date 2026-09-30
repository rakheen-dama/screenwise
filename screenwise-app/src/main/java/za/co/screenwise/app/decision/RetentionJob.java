package za.co.screenwise.app.decision;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Replaces {@code decision.original_text} with a salted hash once the decision is older than the
 * retention period (docs/design/13-privacy-security.md). Verdicts, signals and
 * {@code normalised_text} are kept for metrics, as the owner decided (inbox, 2026-09-25). An
 * appeal's reason, which a user wrote, is cleared once the appeal is older than the same period.
 * Exemplars are not touched: their rule is an open inbox question (T-030).
 *
 * <p>Off unless {@code screenwise.retention.enabled}; see {@link RetentionProperties}. Each run
 * hashes in batches until none are left. Metrics: {@code screenwise.retention.hashed} and
 * {@code screenwise.retention.failures}. A failure is logged by exception class and retried on the
 * next run; rows already hashed stay hashed.
 */
@Component
class RetentionJob {

    private static final Logger log = LoggerFactory.getLogger(RetentionJob.class);

    private final RetentionStore store;
    private final Clock clock;
    private final int batchSize;
    private final @Nullable Duration period;
    private final @Nullable TextHasher hasher;
    private final Counter hashed;
    private final Counter failures;

    RetentionJob(RetentionProperties properties, RetentionStore store, MeterRegistry meters, Clock clock) {
        this.store = store;
        this.clock = clock;
        this.batchSize = properties.batchSize();
        this.period = properties.enabled() ? properties.period() : null;
        this.hasher = properties.enabled() ? new TextHasher(Objects.requireNonNull(properties.salt())) : null;
        this.hashed = meters.counter("screenwise.retention.hashed");
        this.failures = meters.counter("screenwise.retention.failures");
        log.info(
                "Decision text retention: {}",
                period == null ? "off (original text is kept)" : "original text hashed after " + period);
    }

    @Scheduled(cron = "${screenwise.retention.schedule}", zone = "UTC")
    void run() {
        if (period == null || hasher == null) {
            return;
        }
        Instant cutoff = clock.instant().minus(period);
        hashDecisionText(cutoff, hasher);
        // Apart from the hashing, so a decision that keeps failing to hash cannot hold reasons back.
        clearAppealReasons(cutoff);
    }

    private void hashDecisionText(Instant cutoff, TextHasher hasher) {
        int total = 0;
        try {
            int batch;
            do {
                batch = store.hashOriginalText(cutoff, batchSize, hasher::hash);
                total += batch;
                hashed.increment(batch);
            } while (batch == batchSize);
        } catch (RuntimeException e) {
            failures.increment();
            log.warn(
                    "Retention run failed after {} decisions: {}",
                    total,
                    e.getClass().getName());
            return;
        }
        if (total > 0) {
            log.info("Retention hashed the original text of {} decisions created before {}", total, cutoff);
        }
    }

    private void clearAppealReasons(Instant cutoff) {
        int cleared;
        try {
            cleared = store.clearAppealReasons(cutoff);
        } catch (RuntimeException e) {
            failures.increment();
            log.warn(
                    "Retention could not clear appeal reasons: {}", e.getClass().getName());
            return;
        }
        if (cleared > 0) {
            log.info("Retention cleared the reasons of {} appeals queued before {}", cleared, cutoff);
        }
    }
}
