package za.co.screenwise.app.screening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Random;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class BackoffTest {

    private static final Duration INITIAL = Duration.ofSeconds(5);
    private static final Duration MAX = Duration.ofSeconds(60);

    /** Always the largest jitter, so the sequence is the bare exponential. */
    private static final RandomGenerator TOP = new RandomGenerator() {
        @Override
        public long nextLong() {
            return 0;
        }

        @Override
        public double nextDouble() {
            return 1.0;
        }
    };

    /** Always the smallest jitter: half of the bare delay. */
    private static final RandomGenerator BOTTOM = new RandomGenerator() {
        @Override
        public long nextLong() {
            return 0;
        }

        @Override
        public double nextDouble() {
            return 0.0;
        }
    };

    @Test
    void doublesFromTheInitialDelayUpToTheCapAndStaysThere() {
        Backoff backoff = new Backoff(INITIAL, MAX, TOP);

        assertThat(backoff.nextDelay()).isEqualTo(Duration.ofSeconds(5));
        assertThat(backoff.nextDelay()).isEqualTo(Duration.ofSeconds(10));
        assertThat(backoff.nextDelay()).isEqualTo(Duration.ofSeconds(20));
        assertThat(backoff.nextDelay()).isEqualTo(Duration.ofSeconds(40));
        assertThat(backoff.nextDelay()).isEqualTo(Duration.ofSeconds(60));
        assertThat(backoff.nextDelay()).isEqualTo(Duration.ofSeconds(60));
    }

    @Test
    void jitterKeepsEveryDelayBetweenHalfAndAllOfTheBareDelay() {
        Backoff lowest = new Backoff(INITIAL, MAX, BOTTOM);
        Backoff seeded = new Backoff(INITIAL, MAX, new Random(42));

        assertThat(lowest.nextDelay()).isEqualTo(Duration.ofMillis(2500));
        assertThat(lowest.nextDelay()).isEqualTo(Duration.ofSeconds(5));
        for (int step = 0; step < 20; step++) {
            long bare = Math.min(MAX.toMillis(), INITIAL.toMillis() << Math.min(step, 10));
            Duration delay = seeded.nextDelay();
            assertThat(delay.toMillis())
                    .as("step %d against a bare delay of %d ms", step, bare)
                    .isBetween(bare / 2, bare);
        }
    }

    @Test
    void resetStartsTheSequenceAgain() {
        Backoff backoff = new Backoff(INITIAL, MAX, TOP);
        backoff.nextDelay();
        backoff.nextDelay();

        backoff.reset();

        assertThat(backoff.nextDelay()).isEqualTo(Duration.ofSeconds(5));
    }

    @Test
    void theInitialDelayIsTheFirstWaitEvenWhenItEqualsTheCap() {
        Backoff backoff = new Backoff(MAX, MAX, TOP);

        assertThat(backoff.nextDelay()).isEqualTo(MAX);
        assertThat(backoff.nextDelay()).isEqualTo(MAX);
    }

    @Test
    void doublingNeverOverflowsForAHugeCap() {
        Backoff backoff = new Backoff(Duration.ofMillis(1), Duration.ofDays(365), TOP);

        Duration last = Duration.ZERO;
        for (int i = 0; i < 80; i++) {
            last = backoff.nextDelay();
        }
        assertThat(last).isEqualTo(Duration.ofDays(365));
    }

    @Test
    void theDelaysMustBePositiveAndOrdered() {
        assertThatThrownBy(() -> new Backoff(Duration.ZERO, MAX, TOP))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("initial delay must be positive");
        assertThatThrownBy(() -> new Backoff(MAX, INITIAL, TOP))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("max delay must not be below the initial delay");
    }
}
