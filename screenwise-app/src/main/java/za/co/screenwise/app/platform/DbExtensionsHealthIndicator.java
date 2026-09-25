package za.co.screenwise.app.platform;

import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * Reports DOWN, naming what is missing, when the database lacks a Postgres extension the app needs.
 * Part of the readiness group, so an instance on such a database never takes traffic. A failed query
 * is DOWN with a fixed detail: driver messages name hosts and users and must not reach a response.
 */
@Component("db-extensions")
class DbExtensionsHealthIndicator implements HealthIndicator {

    static final List<String> REQUIRED = List.of("pg_trgm", "vector");

    private static final Logger log = LoggerFactory.getLogger(DbExtensionsHealthIndicator.class);

    private final ExtensionCatalog catalog;

    DbExtensionsHealthIndicator(ExtensionCatalog catalog) {
        this.catalog = catalog;
    }

    @Override
    public Health health() {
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
