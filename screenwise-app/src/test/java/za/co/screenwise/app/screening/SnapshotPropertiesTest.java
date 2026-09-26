package za.co.screenwise.app.screening;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class SnapshotPropertiesTest {

    private static final Duration POLL = Duration.ofSeconds(60);
    private static final Duration RECONNECT = Duration.ofSeconds(5);
    private static final Duration MAX = Duration.ofSeconds(60);

    @Test
    void positiveIntervalsAreAccepted() {
        assertThatNoException().isThrownBy(() -> new SnapshotProperties(POLL, RECONNECT, MAX, false));
        assertThatNoException().isThrownBy(() -> new SnapshotProperties(POLL, RECONNECT, RECONNECT, false));
    }

    @Test
    void aZeroOrNegativePollIntervalIsRefused() {
        assertThatThrownBy(() -> new SnapshotProperties(Duration.ZERO, RECONNECT, MAX, false))
                .hasMessageContaining("poll-interval");
        assertThatThrownBy(() -> new SnapshotProperties(Duration.ofSeconds(-1), RECONNECT, MAX, false))
                .hasMessageContaining("poll-interval");
    }

    @Test
    void aZeroOrNegativeReconnectDelayIsRefused() {
        assertThatThrownBy(() -> new SnapshotProperties(POLL, Duration.ZERO, MAX, false))
                .hasMessageContaining("reconnect-delay");
        assertThatThrownBy(() -> new SnapshotProperties(POLL, Duration.ofSeconds(-1), MAX, false))
                .hasMessageContaining("reconnect-delay");
    }

    @Test
    void aMaxDelayBelowTheFirstDelayIsRefused() {
        assertThatThrownBy(() -> new SnapshotProperties(POLL, RECONNECT, Duration.ofSeconds(4), false))
                .hasMessageContaining("reconnect-max-delay");
    }
}
