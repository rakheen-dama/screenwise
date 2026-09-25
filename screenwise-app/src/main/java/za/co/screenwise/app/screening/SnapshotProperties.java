package za.co.screenwise.app.screening;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Snapshot freshness.
 *
 * @param pollInterval how often the lexicon version is checked, as a fallback for missed notifications
 * @param reconnectDelay wait before the notification listener reconnects after losing its connection
 */
@ConfigurationProperties("screenwise.snapshot")
record SnapshotProperties(
        @DefaultValue("60s") Duration pollInterval,
        @DefaultValue("5s") Duration reconnectDelay) {

    SnapshotProperties {
        if (pollInterval.isNegative() || pollInterval.isZero()) {
            throw new IllegalArgumentException("screenwise.snapshot.poll-interval must be positive");
        }
        if (reconnectDelay.isNegative() || reconnectDelay.isZero()) {
            throw new IllegalArgumentException("screenwise.snapshot.reconnect-delay must be positive");
        }
    }
}
