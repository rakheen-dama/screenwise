package za.co.screenwise.core.vocab;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class CoverageTest {

    @Test
    void theRatioIsTheShareOfKnownTokensAndZeroWithoutTokens() {
        assertThat(new Coverage(4, 4, 0).ratio()).isEqualTo(1.0);
        assertThat(new Coverage(4, 1, 7).ratio()).isEqualTo(0.25);
        assertThat(new Coverage(3, 0, 2).ratio()).isEqualTo(0.0);
        assertThat(new Coverage(0, 0, 0).ratio()).isEqualTo(0.0);
    }

    @Test
    void unknownIsTheTokensNotKnown() {
        assertThat(new Coverage(4, 1, 7).unknown()).isEqualTo(3);
        assertThat(new Coverage(4, 4, 0).unknown()).isZero();
    }

    @Test
    void impossibleCountsAreRejected() {
        assertThatThrownBy(() -> new Coverage(-1, 0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Coverage(1, 2, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Coverage(1, -1, 1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theLongestUnknownIsZeroExactlyWhenEveryTokenIsKnown() {
        assertThatThrownBy(() -> new Coverage(2, 1, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("longestUnknown is positive exactly when a token is unknown");
        assertThatThrownBy(() -> new Coverage(2, 2, 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Coverage(2, 1, -1)).isInstanceOf(IllegalArgumentException.class);
    }
}
