package za.co.screenwise.app.security;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Per-client, per-kind token buckets for this instance. The map is capped: at the cap, buckets that
 * have refilled to capacity are dropped, which loses nothing because a full bucket and a new one are
 * the same; if none is full, a client without a bucket is refused rather than the map growing.
 * Taking happens inside {@link ConcurrentHashMap#compute}, so a bucket is never dropped while a
 * thread is taking from it. Thread-safe.
 */
final class RateLimiter {

    /** About this many: concurrent first calls from new clients can pass the check together. */
    static final int MAX_BUCKETS = 10_000;

    private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);
    private static final long REFUSED_WAIT = TimeUnit.SECONDS.toNanos(1);
    static final long SWEEP_EVERY_NANOS = TimeUnit.SECONDS.toNanos(1);

    /** Kinds of call, each with its own limit. */
    enum Kind {
        SCREEN,
        DEEP_REVIEW,
        APPEAL
    }

    private record Key(ClientId client, Kind kind) {}

    private final ApiLimitProperties.RateLimits limits;
    private final LongSupplier nanoClock;
    private final int maxBuckets;
    private final ConcurrentHashMap<Key, TokenBucket> buckets = new ConcurrentHashMap<>();
    private final AtomicLong lastSweep = new AtomicLong();
    private volatile boolean swept;

    RateLimiter(ApiLimitProperties.RateLimits limits, LongSupplier nanoClock, int maxBuckets) {
        this.limits = limits;
        this.nanoClock = nanoClock;
        this.maxBuckets = maxBuckets;
    }

    /**
     * Takes one call's token for {@code client}.
     *
     * @return 0 when the call may go ahead; otherwise the nanoseconds until it may
     */
    long take(ClientId client, Kind kind) {
        long now = nanoClock.getAsLong();
        Key key = new Key(client, kind);
        if (!buckets.containsKey(key) && buckets.size() >= maxBuckets) {
            sweep(now);
            if (buckets.size() >= maxBuckets) {
                log.warn("Rate limiter holds {} active buckets; refusing a client without one", buckets.size());
                return REFUSED_WAIT;
            }
        }
        long[] wait = new long[1];
        buckets.compute(key, (k, bucket) -> {
            TokenBucket current = bucket == null ? new TokenBucket(limit(k), now) : bucket;
            wait[0] = current.take(now);
            return current;
        });
        return wait[0];
    }

    /**
     * Drops full buckets, at most once per {@link #SWEEP_EVERY_NANOS}: a stream of new clients at the
     * cap must not buy a full scan each. Each removal is atomic with its check, so a bucket someone
     * just took from stays.
     */
    private void sweep(long now) {
        long last = lastSweep.get();
        if ((swept && now - last < SWEEP_EVERY_NANOS) || !lastSweep.compareAndSet(last, now)) {
            return;
        }
        swept = true;
        for (Key held : buckets.keySet()) {
            buckets.computeIfPresent(held, (k, bucket) -> bucket.isFull(now) ? null : bucket);
        }
    }

    /** Buckets held, for tests. */
    int buckets() {
        return buckets.size();
    }

    private TokenBucket.Limit limit(Key key) {
        ApiLimitProperties.ClientLimits override =
                limits.clients().get(key.client().value());
        TokenBucket.Limit chosen = switch (key.kind()) {
            case SCREEN -> override == null ? null : override.screen();
            case DEEP_REVIEW -> override == null ? null : override.deepReview();
            case APPEAL -> override == null ? null : override.appeal();
        };
        if (chosen != null) {
            return chosen;
        }
        return switch (key.kind()) {
            case SCREEN -> limits.screen();
            case DEEP_REVIEW -> limits.deepReview();
            case APPEAL -> limits.appeal();
        };
    }
}
