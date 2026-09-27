package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class DecisionWriterPropertiesTest {

    private static final Duration MS = Duration.ofMillis(1);
    private static final Duration SECOND = Duration.ofSeconds(1);

    @Test
    void aQueueCapacityBelowOneIsRefused() {
        assertThatThrownBy(() -> new DecisionWriterProperties(0, 200, MS, SECOND, SECOND))
                .hasMessageContaining("queue-capacity");
    }

    @Test
    void aBatchSizeBelowOneIsRefused() {
        assertThatThrownBy(() -> new DecisionWriterProperties(10_000, 0, MS, SECOND, SECOND))
                .hasMessageContaining("batch-size");
    }

    @Test
    void aRetryWaitThatIsNotPositiveOrAMaxBelowTheInitialIsRefused() {
        assertThatThrownBy(() -> new DecisionWriterProperties(10, 10, Duration.ZERO, SECOND, SECOND))
                .hasMessageContaining("retry-initial");
        assertThatThrownBy(() -> new DecisionWriterProperties(10, 10, SECOND, MS, SECOND))
                .hasMessageContaining("retry-max");
    }

    @Test
    void aNegativeStopTimeoutIsRefused() {
        assertThatThrownBy(() -> new DecisionWriterProperties(10, 10, MS, SECOND, Duration.ofSeconds(-1)))
                .hasMessageContaining("stop-timeout");
    }
}
