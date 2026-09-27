package za.co.screenwise.app.platform;

import java.time.Duration;
import java.util.random.RandomGenerator;

/**
 * Bounded exponential backoff with equal jitter: the bare delay doubles from {@code initial} up to
 * {@code max}; each wait is half the bare delay plus a random share of the other half, so instances
 * that lost the same database do not all reconnect in the same instant. Not thread-safe: one
 * thread owns one backoff.
 */
public class Backoff {

    private final long initialMillis;
    private final long maxMillis;
    private final RandomGenerator random;
    private long bareMillis;

    /**
     * @throws IllegalArgumentException if {@code initial} is not positive or {@code max} is below it
     */
    public Backoff(Duration initial, Duration max, RandomGenerator random) {
        if (initial.isNegative() || initial.isZero()) {
            throw new IllegalArgumentException("initial delay must be positive");
        }
        if (max.compareTo(initial) < 0) {
            throw new IllegalArgumentException("max delay must not be below the initial delay");
        }
        this.initialMillis = initial.toMillis();
        this.maxMillis = max.toMillis();
        this.random = random;
        this.bareMillis = initialMillis;
    }

    /** The next wait; each call doubles the bare delay until it reaches the cap. */
    public Duration nextDelay() {
        long bare = bareMillis;
        // Saturates instead of overflowing; the cap is reached long before a long would.
        bareMillis = bare >= maxMillis / 2 ? maxMillis : bare * 2;
        long half = bare / 2;
        return Duration.ofMillis(half + Math.round(random.nextDouble() * (bare - half)));
    }

    /** Back to the initial delay, after a connection succeeded. */
    public void reset() {
        bareMillis = initialMillis;
    }
}
