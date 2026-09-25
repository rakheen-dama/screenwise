package za.co.screenwise.app.screening;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class SnapshotPropertiesTest {

    @Test
    void positiveIntervalsAreAccepted() {
        assertThatNoException().isThrownBy(() -> new SnapshotProperties(Duration.ofSeconds(60), Duration.ofSeconds(5)));
    }

    @Test
    void aZeroOrNegativePollIntervalIsRefused() {
        assertThatThrownBy(() -> new SnapshotProperties(Duration.ZERO, Duration.ofSeconds(5)))
                .hasMessageContaining("poll-interval");
        assertThatThrownBy(() -> new SnapshotProperties(Duration.ofSeconds(-1), Duration.ofSeconds(5)))
                .hasMessageContaining("poll-interval");
    }

    @Test
    void aZeroOrNegativeReconnectDelayIsRefused() {
        assertThatThrownBy(() -> new SnapshotProperties(Duration.ofSeconds(60), Duration.ZERO))
                .hasMessageContaining("reconnect-delay");
        assertThatThrownBy(() -> new SnapshotProperties(Duration.ofSeconds(60), Duration.ofSeconds(-1)))
                .hasMessageContaining("reconnect-delay");
    }
}
