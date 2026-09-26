package za.co.screenwise.core.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import za.co.screenwise.core.engine.Verdict;

class ThresholdsTest {

    @ParameterizedTest(name = "score {0} against review above 0.5, block above 0.8 -> {1}")
    @CsvSource({
        "0.0, ALLOW",
        "0.49, ALLOW",
        "0.5, ALLOW",
        "0.51, REVIEW",
        "0.79, REVIEW",
        "0.8, REVIEW",
        "0.81, BLOCK",
        "1.0, BLOCK"
    })
    void aScoreAtAThresholdTakesTheLenientSide(double score, Verdict expected) {
        assertThat(Thresholds.of(0.5, 0.8).verdictFor(score)).isEqualTo(expected);
    }

    @Test
    void oneMeansNeverBecauseNoScoreExceedsIt() {
        assertThat(Thresholds.PASS).isEqualTo(Thresholds.of(1.0, 1.0));
        assertThat(Thresholds.PASS.verdictFor(1.0)).isEqualTo(Verdict.ALLOW);
        assertThat(Thresholds.reviewAbove(0.5)).isEqualTo(Thresholds.of(0.5, 1.0));
        assertThat(Thresholds.reviewAbove(0.5).verdictFor(1.0)).isEqualTo(Verdict.REVIEW);
    }

    @Test
    void equalThresholdsLeaveNoReviewBand() {
        Thresholds thresholds = Thresholds.of(0.5, 0.5);

        assertThat(thresholds.verdictFor(0.5)).isEqualTo(Verdict.ALLOW);
        assertThat(thresholds.verdictFor(0.5000001)).isEqualTo(Verdict.BLOCK);
    }

    @Test
    void negativeZeroIsStoredAsZeroSoEqualityIsStructural() {
        assertThat(Thresholds.of(-0.0, -0.0)).isEqualTo(Thresholds.of(0.0, 0.0));
    }

    @Test
    void validationNamesTheFieldAndNeverTheValue() {
        assertThatThrownBy(() -> Thresholds.of(1.1, 1.0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("review must be in [0, 1]");
        assertThatThrownBy(() -> Thresholds.of(Double.NaN, 1.0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("review must be in [0, 1]");
        assertThatThrownBy(() -> Thresholds.of(0.0, -0.1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("block must be in [0, 1]");
        assertThatThrownBy(() -> Thresholds.of(0.9, 0.8))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("review must not be above block");
    }
}
