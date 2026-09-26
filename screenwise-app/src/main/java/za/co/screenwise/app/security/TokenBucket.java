package za.co.screenwise.app.security;

import java.util.concurrent.TimeUnit;

/**
 * One client's allowance for one kind of call: holds up to {@code capacity} tokens, refills at
 * {@code perSecond}, and each allowed call takes one. Time is passed in as {@link System#nanoTime()}
 * readings, so the arithmetic is tested without waiting. Thread-safe.
 */
final class TokenBucket {

    private static final double NANOS_PER_SECOND = TimeUnit.SECONDS.toNanos(1);

    /**
     * A bucket's shape.
     *
     * @param capacity the burst: calls allowed at once from a full bucket, at least 1
     * @param perSecond the sustained rate, above 0
     */
    record Limit(int capacity, double perSecond) {
        Limit {
            if (capacity < 1) {
                throw new IllegalArgumentException("rate limit capacity must be at least 1");
            }
            if (!(perSecond > 0) || Double.isInfinite(perSecond)) {
                throw new IllegalArgumentException("rate limit per-second must be a positive number");
            }
        }
    }

    private final Limit limit;
    private double tokens;
    private long updated;

    /** A full bucket at {@code now}. */
    TokenBucket(Limit limit, long now) {
        this.limit = limit;
        this.tokens = limit.capacity();
        this.updated = now;
    }

    /**
     * Takes a token at {@code now} if there is one.
     *
     * @return 0 when the call is allowed; otherwise the nanoseconds until a token is available, and
     *     nothing is taken
     */
    synchronized long take(long now) {
        double elapsedSeconds = Math.max(0, now - updated) / NANOS_PER_SECOND;
        tokens = Math.min(limit.capacity(), tokens + elapsedSeconds * limit.perSecond());
        updated = now;
        if (tokens >= 1) {
            tokens -= 1;
            return 0;
        }
        return (long) Math.ceil((1 - tokens) / limit.perSecond() * NANOS_PER_SECOND);
    }

    /** Whether the bucket has refilled to capacity by {@code now}: then it holds no state worth keeping. */
    synchronized boolean isFull(long now) {
        double elapsedSeconds = Math.max(0, now - updated) / NANOS_PER_SECOND;
        return tokens + elapsedSeconds * limit.perSecond() >= limit.capacity();
    }

    /** A wait for the {@code Retry-After} header: whole seconds, rounded up, at least one. */
    static long retryAfterSeconds(long waitNanos) {
        return Math.max(1, (long) Math.ceil(waitNanos / NANOS_PER_SECOND));
    }
}
