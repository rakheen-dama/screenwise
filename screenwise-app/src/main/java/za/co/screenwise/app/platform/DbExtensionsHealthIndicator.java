package za.co.screenwise.app.platform;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * Reports DOWN, naming what is missing, when the database lacks a Postgres extension the app needs.
 * Part of the readiness group, so an instance on such a database never takes traffic. A failed query
 * is DOWN with a fixed detail: driver messages name hosts and users and must not reach a response.
 *
 * <p>The answer is reused for {@link #CACHE_FOR}: probes are unauthenticated and frequent, and the
 * extensions change only with a migration, so each probe need not query {@code pg_extension}.
 */
@Component("db-extensions")
class DbExtensionsHealthIndicator implements HealthIndicator {

    static final List<String> REQUIRED = List.of("pg_trgm", "vector");

    private static final Logger log = LoggerFactory.getLogger(DbExtensionsHealthIndicator.class);

    static final Duration CACHE_FOR = Duration.ofSeconds(5);

    private final ExtensionCatalog catalog;
    private final Clock clock;
    private volatile @Nullable Answer last;

    private record Answer(Health health, Instant at) {}

    DbExtensionsHealthIndicator(ExtensionCatalog catalog, Clock clock) {
        this.catalog = catalog;
        this.clock = clock;
    }

    @Override
    public Health health() {
        Instant now = clock.instant();
        Answer cached = last;
        if (cached != null && now.isBefore(cached.at().plus(CACHE_FOR))) {
            return cached.health();
        }
        // Two probes racing past an expired answer both query; harmless, and cheaper than a lock.
        Health health = check();
        last = new Answer(health, now);
        return health;
    }

    private Health check() {
        Set<String> installed;
        try {
            installed = catalog.installed(REQUIRED);
        } catch (RuntimeException e) {
            log.warn("Postgres extension check failed: {}", e.getClass().getName());
            log.debug("Postgres extension check failure", e);
            return Health.down().withDetail("error", "query failed").build();
        }
        List<String> missing =
                REQUIRED.stream().filter(name -> !installed.contains(name)).toList();
        return missing.isEmpty()
                ? Health.up().withDetail("extensions", REQUIRED).build()
                : Health.down().withDetail("missing", missing).build();
    }
}
