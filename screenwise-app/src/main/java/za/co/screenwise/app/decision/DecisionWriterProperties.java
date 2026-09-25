package za.co.screenwise.app.decision;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Sizing for the {@link DecisionWriter}.
 *
 * @param queueCapacity decisions held in memory awaiting a write; beyond this, new ones are dropped
 * @param batchSize most decisions written in one transaction
 */
@ConfigurationProperties("screenwise.decisions")
record DecisionWriterProperties(
        @DefaultValue("10000") int queueCapacity,
        @DefaultValue("200") int batchSize) {

    DecisionWriterProperties {
        if (queueCapacity < 1) {
            throw new IllegalArgumentException("screenwise.decisions.queue-capacity must be at least 1");
        }
        if (batchSize < 1) {
            throw new IllegalArgumentException("screenwise.decisions.batch-size must be at least 1");
        }
    }
}
