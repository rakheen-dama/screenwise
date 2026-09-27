package za.co.screenwise.app.decision;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Sizing and timing for the {@link DecisionWriter} (ADR 0011).
 *
 * @param queueCapacity decisions held in memory awaiting a write; beyond this, screening answers 503
 * @param batchSize most decisions written in one transaction
 * @param retryInitial first wait before retrying a batch the database could not take
 * @param retryMax longest wait between retries
 * @param stopTimeout how long stopping may spend writing what is still queued; below Spring's
 *     shutdown phase timeout (30 s by default), so the writer finishes inside it
 */
@ConfigurationProperties("screenwise.decisions")
record DecisionWriterProperties(
        @DefaultValue("10000") int queueCapacity,
        @DefaultValue("200") int batchSize,
        @DefaultValue("100ms") Duration retryInitial,
        @DefaultValue("30s") Duration retryMax,
        @DefaultValue("20s") Duration stopTimeout) {

    DecisionWriterProperties {
        if (queueCapacity < 1) {
            throw new IllegalArgumentException("screenwise.decisions.queue-capacity must be at least 1");
        }
        if (batchSize < 1) {
            throw new IllegalArgumentException("screenwise.decisions.batch-size must be at least 1");
        }
        if (retryInitial.isNegative() || retryInitial.isZero() || retryMax.compareTo(retryInitial) < 0) {
            throw new IllegalArgumentException(
                    "screenwise.decisions.retry-initial must be positive and retry-max at least as long");
        }
        if (stopTimeout.isNegative()) {
            throw new IllegalArgumentException("screenwise.decisions.stop-timeout must not be negative");
        }
    }
}
