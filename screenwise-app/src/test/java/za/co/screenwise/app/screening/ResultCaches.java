package za.co.screenwise.app.screening;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;

/** Result caches for tests. */
final class ResultCaches {

    private ResultCaches() {}

    static ResultCache small() {
        return new ResultCache(new ResultCacheProperties(100, Duration.ofMinutes(1)), new SimpleMeterRegistry());
    }
}
