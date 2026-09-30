package za.co.screenwise.app.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import za.co.screenwise.app.security.RateLimiter.Kind;

class RateLimiterTest {

    private static final long SECOND = TimeUnit.SECONDS.toNanos(1);
    private static final ClientId A = new ClientId("client-a");
    private static final ClientId B = new ClientId("client-b");

    private final AtomicLong now = new AtomicLong(1_000 * SECOND);

    private RateLimiter limiter(ApiLimitProperties.RateLimits limits, int maxBuckets) {
        return new RateLimiter(limits, now::get, maxBuckets);
    }

    private static ApiLimitProperties.RateLimits limits(
            int screen, int deepReview, Map<String, ApiLimitProperties.ClientLimits> clients) {
        return new ApiLimitProperties.RateLimits(
                new TokenBucket.Limit(screen, 1), new TokenBucket.Limit(deepReview, 1), APPEALS, clients);
    }

    private static final TokenBucket.Limit APPEALS = new TokenBucket.Limit(1, 1);

    @Test
    void appealsHaveTheirOwnBucketAndOverride() {
        var override = new ApiLimitProperties.ClientLimits(null, null, new TokenBucket.Limit(2, 1));
        var limiter = limiter(limits(1, 1, Map.of("client-a", override)), 100);

        assertThat(limiter.take(A, Kind.SCREEN)).isZero();
        assertThat(limiter.take(A, Kind.APPEAL)).isZero();
        assertThat(limiter.take(A, Kind.APPEAL)).isZero();
        assertThat(limiter.take(A, Kind.APPEAL)).isPositive();
        assertThat(limiter.take(B, Kind.APPEAL)).isZero();
        assertThat(limiter.take(B, Kind.APPEAL)).isPositive();
    }

    @Test
    void eachClientHasItsOwnBucket() {
        var limiter = limiter(limits(1, 1, Map.of()), 100);

        assertThat(limiter.take(A, Kind.SCREEN)).isZero();
        assertThat(limiter.take(A, Kind.SCREEN)).isPositive();
        assertThat(limiter.take(B, Kind.SCREEN)).isZero();
    }

    @Test
    void screeningAndDeepReviewAreLimitedSeparately() {
        var limiter = limiter(limits(1, 2, Map.of()), 100);

        limiter.take(A, Kind.SCREEN);
        assertThat(limiter.take(A, Kind.SCREEN)).isPositive();
        assertThat(limiter.take(A, Kind.DEEP_REVIEW)).isZero();
        assertThat(limiter.take(A, Kind.DEEP_REVIEW)).isZero();
        assertThat(limiter.take(A, Kind.DEEP_REVIEW)).isPositive();
    }

    @Test
    void aClientOverrideReplacesTheDefaultForThatClientAndKindOnly() {
        var override = new ApiLimitProperties.ClientLimits(new TokenBucket.Limit(3, 1), null, null);
        var limiter = limiter(limits(1, 1, Map.of("client-a", override)), 100);

        assertThat(limiter.take(A, Kind.SCREEN)).isZero();
        assertThat(limiter.take(A, Kind.SCREEN)).isZero();
        assertThat(limiter.take(A, Kind.SCREEN)).isZero();
        assertThat(limiter.take(A, Kind.SCREEN)).isPositive();
        assertThat(limiter.take(A, Kind.DEEP_REVIEW)).isZero();
        assertThat(limiter.take(A, Kind.DEEP_REVIEW)).isPositive();
        assertThat(limiter.take(B, Kind.SCREEN)).isZero();
        assertThat(limiter.take(B, Kind.SCREEN)).isPositive();
    }

    @Test
    void atTheCapFullBucketsAreDroppedWhichLosesNothing() {
        var limiter = limiter(limits(1, 1, Map.of()), 2);
        limiter.take(A, Kind.SCREEN);
        limiter.take(B, Kind.SCREEN);
        now.addAndGet(SECOND); // both refilled to capacity: they carry no state

        assertThat(limiter.take(new ClientId("client-c"), Kind.SCREEN)).isZero();
        assertThat(limiter.buckets()).isEqualTo(1);
        // A starts again from a full bucket, exactly where its dropped one stood.
        assertThat(limiter.take(A, Kind.SCREEN)).isZero();
    }

    @Test
    void atTheCapWithNoBucketFullANewClientIsRefusedRatherThanTheMapGrowing() {
        var limiter = limiter(limits(1, 1, Map.of()), 2);
        limiter.take(A, Kind.SCREEN);
        limiter.take(B, Kind.SCREEN);

        assertThat(limiter.take(new ClientId("client-c"), Kind.SCREEN)).isPositive();
        assertThat(limiter.buckets()).isEqualTo(2);
        // Known clients carry on.
        now.addAndGet(SECOND);
        assertThat(limiter.take(A, Kind.SCREEN)).isZero();
    }

    @Test
    void atTheCapTheMapIsSweptAtMostOncePerIntervalSoNewClientsCannotForceAScanEachTime() {
        var fastRefill = new ApiLimitProperties.RateLimits(
                new TokenBucket.Limit(1, 10), new TokenBucket.Limit(1, 10), APPEALS, Map.of());
        var limiter = limiter(fastRefill, 2);
        limiter.take(A, Kind.SCREEN);
        limiter.take(B, Kind.SCREEN);
        long start = now.get();
        assertThat(limiter.take(new ClientId("client-c"), Kind.SCREEN)).isPositive(); // swept: none full

        now.set(start + SECOND / 2); // both full again, but the last sweep was half a second ago
        assertThat(limiter.take(new ClientId("client-d"), Kind.SCREEN)).isPositive();
        assertThat(limiter.buckets()).isEqualTo(2);

        now.set(start + RateLimiter.SWEEP_EVERY_NANOS);
        assertThat(limiter.take(new ClientId("client-d"), Kind.SCREEN)).isZero();
        assertThat(limiter.buckets()).isEqualTo(1);
    }

    @Test
    void underConcurrencyExactlyTheCapacitySucceeds() throws Exception {
        var limiter = limiter(limits(50, 1, Map.of()), 100);
        var start = new CountDownLatch(1);
        List<Future<Long>> results = new ArrayList<>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 500; i++) {
                results.add(executor.submit(() -> {
                    start.await();
                    return limiter.take(A, Kind.SCREEN);
                }));
            }
            start.countDown();
        }
        long allowed = 0;
        for (Future<Long> result : results) {
            if (result.get() == 0) {
                allowed++;
            }
        }

        assertThat(allowed).isEqualTo(50);
    }
}
