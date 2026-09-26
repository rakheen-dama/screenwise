package za.co.screenwise.app.security;

import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * Limits on the client API: the largest request body and the per-client rate limits. Rate limits
 * are per instance, so with several instances a client's effective limit is that many times the
 * configured one (docs/design/03-api.md).
 *
 * @param maxRequestSize the largest {@code /v1} request body; default 8 KB, well above the largest
 *     valid screen request (100 code points JSON-escaped plus the other fields is under 3 KB)
 * @param rateLimits per-client rate limits
 */
@ConfigurationProperties("screenwise.api")
record ApiLimitProperties(DataSize maxRequestSize, RateLimits rateLimits) {

    static final DataSize DEFAULT_MAX_REQUEST_SIZE = DataSize.ofKilobytes(8);

    ApiLimitProperties(@Nullable DataSize maxRequestSize, @Nullable RateLimits rateLimits) {
        this.maxRequestSize = maxRequestSize == null ? DEFAULT_MAX_REQUEST_SIZE : maxRequestSize;
        if (this.maxRequestSize.toBytes() < 1) {
            throw new IllegalArgumentException("screenwise.api.max-request-size must be positive");
        }
        this.rateLimits = rateLimits == null ? new RateLimits(null, null, null) : rateLimits;
    }

    /**
     * Rate limits by kind of call, with overrides per client id.
     *
     * @param screen {@code POST /v1/screen}; default a burst of 100 at 50 per second
     * @param deepReview {@code POST /v1/decisions/{id}/deep-review}, which costs LLM spend in Phase 2;
     *     default a burst of 20 at 5 per second
     * @param clients overrides by client id
     */
    record RateLimits(TokenBucket.Limit screen, TokenBucket.Limit deepReview, Map<String, ClientLimits> clients) {

        static final TokenBucket.Limit DEFAULT_SCREEN = new TokenBucket.Limit(100, 50);
        static final TokenBucket.Limit DEFAULT_DEEP_REVIEW = new TokenBucket.Limit(20, 5);

        RateLimits(
                TokenBucket.@Nullable Limit screen,
                TokenBucket.@Nullable Limit deepReview,
                @Nullable Map<String, ClientLimits> clients) {
            this.screen = screen == null ? DEFAULT_SCREEN : screen;
            this.deepReview = deepReview == null ? DEFAULT_DEEP_REVIEW : deepReview;
            this.clients = clients == null ? Map.of() : Map.copyOf(clients);
        }
    }

    /**
     * One client's overrides; an absent one keeps the default.
     *
     * @param screen its screening limit
     * @param deepReview its deep-review limit
     */
    record ClientLimits(TokenBucket.@Nullable Limit screen, TokenBucket.@Nullable Limit deepReview) {}
}
