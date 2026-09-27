package za.co.screenwise.app.screening;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Bounds of the {@link ResultCache}.
 *
 * @param maximumSize most results held
 * @param expireAfterWrite how long a result is held; short, because its key holds screened text
 */
@ConfigurationProperties("screenwise.result-cache")
record ResultCacheProperties(
        @DefaultValue("10000") long maximumSize,
        @DefaultValue("10m") Duration expireAfterWrite) {

    ResultCacheProperties {
        if (maximumSize < 0) {
            throw new IllegalArgumentException("screenwise.result-cache.maximum-size must not be negative");
        }
        if (expireAfterWrite.isNegative()) {
            throw new IllegalArgumentException("screenwise.result-cache.expire-after-write must not be negative");
        }
    }
}
