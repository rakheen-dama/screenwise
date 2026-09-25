package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class DecisionWriterPropertiesTest {

    @Test
    void aQueueCapacityBelowOneIsRefused() {
        assertThatThrownBy(() -> new DecisionWriterProperties(0, 200)).hasMessageContaining("queue-capacity");
    }

    @Test
    void aBatchSizeBelowOneIsRefused() {
        assertThatThrownBy(() -> new DecisionWriterProperties(10_000, 0)).hasMessageContaining("batch-size");
    }
}
