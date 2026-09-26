package za.co.screenwise.app.screening;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Snapshot freshness.
 *
 * @param pollInterval how often the lexicon version is checked, as a fallback for missed
 *     notifications; also how often the listener's connection is kept alive
 * @param reconnectDelay the first wait before the notification listener reconnects after losing its
 *     connection; each further failure doubles it
 * @param reconnectMaxDelay the longest wait between reconnect attempts
 * @param allowEmptyLexicon whether readiness may be UP while the served snapshot has no ACTIVE
 *     lexicon entries; off by default, so a production instance never takes traffic it cannot
 *     settle (owner, inbox 2026-09-25). A fresh development database needs it or an import.
 */
@ConfigurationProperties("screenwise.snapshot")
record SnapshotProperties(
        @DefaultValue("60s") Duration pollInterval,
        @DefaultValue("5s") Duration reconnectDelay,
        @DefaultValue("60s") Duration reconnectMaxDelay,
        @DefaultValue("false") boolean allowEmptyLexicon) {

    SnapshotProperties {
        if (pollInterval.isNegative() || pollInterval.isZero()) {
            throw new IllegalArgumentException("screenwise.snapshot.poll-interval must be positive");
        }
        if (reconnectDelay.isNegative() || reconnectDelay.isZero()) {
            throw new IllegalArgumentException("screenwise.snapshot.reconnect-delay must be positive");
        }
        if (reconnectMaxDelay.compareTo(reconnectDelay) < 0) {
            throw new IllegalArgumentException(
                    "screenwise.snapshot.reconnect-max-delay must not be below reconnect-delay");
        }
    }
}
