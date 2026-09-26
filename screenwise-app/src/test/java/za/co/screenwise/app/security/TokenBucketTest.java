package za.co.screenwise.app.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class TokenBucketTest {

    private static final long SECOND = TimeUnit.SECONDS.toNanos(1);
    private static final long T0 = 1_000 * SECOND;

    @Test
    void aFullBucketAllowsItsCapacityAtOnceThenRefuses() {
        var bucket = new TokenBucket(new TokenBucket.Limit(3, 1), T0);

        assertThat(bucket.take(T0)).isZero();
        assertThat(bucket.take(T0)).isZero();
        assertThat(bucket.take(T0)).isZero();
        assertThat(bucket.take(T0)).isPositive();
    }

    @Test
    void aRefusalSaysHowLongUntilTheNextToken() {
        var bucket = new TokenBucket(new TokenBucket.Limit(1, 2), T0);
        bucket.take(T0);

        assertThat(bucket.take(T0)).isEqualTo(SECOND / 2);
        assertThat(bucket.take(T0 + SECOND / 4)).isEqualTo(SECOND / 4);
    }

    @Test
    void tokensComeBackAtTheRefillRate() {
        var bucket = new TokenBucket(new TokenBucket.Limit(2, 1), T0);
        bucket.take(T0);
        bucket.take(T0);

        assertThat(bucket.take(T0 + SECOND)).isZero();
        assertThat(bucket.take(T0 + SECOND)).isPositive();
    }

    @Test
    void refillStopsAtCapacityHoweverLongTheBucketSatIdle() {
        var bucket = new TokenBucket(new TokenBucket.Limit(2, 1), T0);
        long later = T0 + 3_600 * SECOND;

        assertThat(bucket.take(later)).isZero();
        assertThat(bucket.take(later)).isZero();
        assertThat(bucket.take(later)).isPositive();
    }

    @Test
    void aRefusedRequestTakesNothing() {
        var bucket = new TokenBucket(new TokenBucket.Limit(1, 1), T0);
        bucket.take(T0);
        for (int i = 0; i < 100; i++) {
            bucket.take(T0 + SECOND / 2);
        }

        assertThat(bucket.take(T0 + SECOND)).isZero();
    }

    @Test
    void aFractionalRateRefillsSlowly() {
        var bucket = new TokenBucket(new TokenBucket.Limit(1, 0.5), T0);
        bucket.take(T0);

        assertThat(bucket.take(T0 + SECOND)).isEqualTo(SECOND);
        assertThat(bucket.take(T0 + 2 * SECOND)).isZero();
    }

    @Test
    void aBucketIsFullAgainOnceItHasRefilledToCapacity() {
        var bucket = new TokenBucket(new TokenBucket.Limit(2, 1), T0);
        assertThat(bucket.isFull(T0)).isTrue();
        bucket.take(T0);

        assertThat(bucket.isFull(T0 + SECOND / 2)).isFalse();
        assertThat(bucket.isFull(T0 + SECOND)).isTrue();
    }

    @Test
    void retryAfterIsWholeSecondsRoundedUpAndAtLeastOne() {
        assertThat(TokenBucket.retryAfterSeconds(1)).isEqualTo(1);
        assertThat(TokenBucket.retryAfterSeconds(SECOND)).isEqualTo(1);
        assertThat(TokenBucket.retryAfterSeconds(SECOND + 1)).isEqualTo(2);
        assertThat(TokenBucket.retryAfterSeconds(0)).isEqualTo(1);
    }

    @Test
    void aLimitNeedsAPositiveCapacityAndRate() {
        assertThatThrownBy(() -> new TokenBucket.Limit(0, 1)).hasMessageContaining("capacity");
        assertThatThrownBy(() -> new TokenBucket.Limit(1, 0)).hasMessageContaining("per-second");
        assertThatThrownBy(() -> new TokenBucket.Limit(1, Double.NaN)).hasMessageContaining("per-second");
    }
}
