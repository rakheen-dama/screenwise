package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class RetentionPropertiesTest {

    private static final String SALT = "a-salt-of-at-least-thirty-two-characters";

    @Test
    void offNeedsNeitherAPeriodNorASalt() {
        RetentionProperties off = new RetentionProperties(false, null, 500, null);

        assertThat(off.enabled()).isFalse();
    }

    @Test
    void onWithoutAPeriodIsRefusedBecauseTheInformationOfficerSetsIt() {
        assertThatThrownBy(() -> new RetentionProperties(true, null, 500, SALT))
                .hasMessageContaining("screenwise.retention.period");
    }

    @Test
    void aPeriodThatIsNotPositiveIsRefused() {
        assertThatThrownBy(() -> new RetentionProperties(true, Duration.ZERO, 500, SALT))
                .hasMessageContaining("screenwise.retention.period");
    }

    @Test
    void onWithoutASaltOrWithAShortOneIsRefused() {
        assertThatThrownBy(() -> new RetentionProperties(true, Duration.ofDays(365), 500, null))
                .hasMessageContaining("screenwise.retention.salt");
        assertThatThrownBy(() -> new RetentionProperties(true, Duration.ofDays(365), 500, "short"))
                .hasMessageContaining("screenwise.retention.salt")
                .hasMessageNotContaining("short");
    }

    @Test
    void aBatchSizeBelowOneIsRefused() {
        assertThatThrownBy(() -> new RetentionProperties(false, null, 0, null))
                .hasMessageContaining("screenwise.retention.batch-size");
    }

    @Test
    void theSaltNeverPrints() {
        RetentionProperties on = new RetentionProperties(true, Duration.ofDays(365), 500, SALT);

        assertThat(on.toString()).doesNotContain(SALT).contains("PT8760H", "enabled=true");
    }
}
