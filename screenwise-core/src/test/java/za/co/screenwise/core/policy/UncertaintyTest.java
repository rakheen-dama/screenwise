package za.co.screenwise.core.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class UncertaintyTest {

    @ParameterizedTest(name = "a model scoring {0} is confident at 0.9: {1}")
    @CsvSource({"0.0, true", "0.1, true", "0.11, false", "0.5, false", "0.89, false", "0.9, true", "1.0, true"})
    void aModelIsConfidentWhenItsCertaintyReachesTheThresholdEitherWay(double score, boolean expected) {
        assertThat(new Uncertainty(0.6, 0.9).isConfident(score)).isEqualTo(expected);
    }

    @Test
    void certaintyIsTheDistanceFromAnEvenGuess() {
        assertThat(Uncertainty.certainty(0.2)).isEqualTo(0.8);
        assertThat(Uncertainty.certainty(0.7)).isEqualTo(0.7);
        assertThat(Uncertainty.certainty(0.5)).isEqualTo(0.5);
    }

    @Test
    void validationNamesTheFieldAndNeverTheValue() {
        assertThatThrownBy(() -> new Uncertainty(1.5, 0.9))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("minimumCoverage must be in [0, 1]");
        assertThatThrownBy(() -> new Uncertainty(0.6, Double.NaN))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("modelConfidence must be in [0, 1]");
        assertThat(new Uncertainty(-0.0, -0.0)).isEqualTo(new Uncertainty(0.0, 0.0));
    }
}
