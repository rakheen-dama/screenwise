package za.co.screenwise.core.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.taxonomy.Severity;

class SeverityThresholdsTest {

    private static final Thresholds BAND = Thresholds.of(0.5, 0.8);

    @Test
    void fromAFloorAppliesTheBandAtAndAboveItAndPassesBelow() {
        SeverityThresholds thresholds = SeverityThresholds.from(Severity.MEDIUM, BAND);

        assertThat(thresholds.at(Severity.LOW)).isEqualTo(Thresholds.PASS);
        assertThat(thresholds.at(Severity.MEDIUM)).isEqualTo(BAND);
        assertThat(thresholds.at(Severity.HIGH)).isEqualTo(BAND);
        assertThat(thresholds.at(Severity.SEVERE)).isEqualTo(BAND);
        assertThat(SeverityThresholds.from(Severity.LOW, BAND)).isEqualTo(SeverityThresholds.all(BAND));
    }

    @Test
    void ofListsTheFourSeveritiesInOrder() {
        SeverityThresholds thresholds =
                SeverityThresholds.of(Thresholds.PASS, Thresholds.reviewAbove(0.5), BAND, Thresholds.of(0.2, 0.3));

        assertThat(thresholds.at(Severity.LOW)).isEqualTo(Thresholds.PASS);
        assertThat(thresholds.at(Severity.MEDIUM)).isEqualTo(Thresholds.reviewAbove(0.5));
        assertThat(thresholds.at(Severity.HIGH)).isEqualTo(BAND);
        assertThat(thresholds.at(Severity.SEVERE)).isEqualTo(Thresholds.of(0.2, 0.3));
    }

    @Test
    void aCleanSignalNeverDecides() {
        assertThat(SeverityThresholds.all(Thresholds.of(0.0, 0.0)).at(Severity.NONE))
                .isEqualTo(Thresholds.PASS);
    }

    @Test
    void theMapIsCopiedAndEqualityIsStructural() {
        Map<Severity, Thresholds> source = new EnumMap<>(Severity.class);
        for (Severity severity : Severity.values()) {
            if (severity != Severity.NONE) {
                source.put(severity, BAND);
            }
        }
        SeverityThresholds thresholds = new SeverityThresholds(source);
        source.put(Severity.LOW, Thresholds.PASS);

        assertThat(thresholds).isEqualTo(SeverityThresholds.all(BAND));
        assertThat(thresholds.bySeverity())
                .containsOnlyKeys(Severity.LOW, Severity.MEDIUM, Severity.HIGH, Severity.SEVERE);
        assertThatThrownBy(() -> thresholds.bySeverity().put(Severity.LOW, BAND))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void everySeverityButNoneIsRequiredAndNoneIsRejected() {
        Map<Severity, Thresholds> missingHigh = new EnumMap<>(Map.of(
                Severity.LOW, BAND,
                Severity.MEDIUM, BAND,
                Severity.SEVERE, BAND));
        assertThatThrownBy(() -> new SeverityThresholds(missingHigh))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("thresholds for severity HIGH are missing");

        Map<Severity, Thresholds> withNone =
                new EnumMap<>(SeverityThresholds.all(BAND).bySeverity());
        withNone.put(Severity.NONE, BAND);
        assertThatThrownBy(() -> new SeverityThresholds(withNone))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("severity NONE takes no thresholds");
    }
}
