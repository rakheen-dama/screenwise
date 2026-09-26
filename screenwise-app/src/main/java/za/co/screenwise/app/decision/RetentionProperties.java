package za.co.screenwise.app.decision;

import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * When {@link RetentionJob} replaces {@code decision.original_text} with a salted hash
 * (docs/design/13-privacy-security.md). Off by default: the period is the information officer's to
 * set, so there is no default for it, and turning the job on without one stops start-up.
 *
 * @param enabled whether the job runs
 * @param period how long original text is kept after the decision; required when enabled
 * @param batchSize most decisions hashed in one transaction
 * @param salt the HMAC key, from the environment ({@code SCREENWISE_RETENTION_SALT}), at least 32
 *     characters; required when enabled. Changing it makes later hashes incomparable with earlier
 *     ones, so it is set once per deployment.
 */
@ConfigurationProperties("screenwise.retention")
record RetentionProperties(
        @DefaultValue("false") boolean enabled,
        @Nullable Duration period,
        @DefaultValue("500") int batchSize,
        @Nullable String salt) {

    static final int MIN_SALT_LENGTH = 32;

    RetentionProperties {
        if (batchSize < 1) {
            throw new IllegalArgumentException("screenwise.retention.batch-size must be at least 1");
        }
        if (enabled && (period == null || period.isNegative() || period.isZero())) {
            throw new IllegalArgumentException(
                    "screenwise.retention.period must be set to a positive duration when retention is enabled");
        }
        if (enabled && (salt == null || salt.length() < MIN_SALT_LENGTH)) {
            throw new IllegalArgumentException("screenwise.retention.salt must be at least " + MIN_SALT_LENGTH
                    + " characters when retention is enabled");
        }
    }

    @Override
    public String toString() {
        return "RetentionProperties[enabled=" + enabled + ", period=" + period + ", batchSize=" + batchSize + ", salt="
                + (salt == null ? "unset" : "set") + "]";
    }
}
