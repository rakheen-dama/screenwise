package za.co.screenwise.app.platform;

import java.util.List;
import java.util.Set;
import org.springframework.boot.health.contributor.AbstractHealthIndicator;
import org.springframework.boot.health.contributor.Health;
import org.springframework.stereotype.Component;

/**
 * Reports DOWN, naming what is missing, when the database lacks a Postgres extension the app needs.
 * Part of the readiness group, so an instance on such a database never takes traffic.
 */
@Component("db-extensions")
class DbExtensionsHealthIndicator extends AbstractHealthIndicator {

    static final List<String> REQUIRED = List.of("pg_trgm", "vector");

    private final ExtensionCatalog catalog;

    DbExtensionsHealthIndicator(ExtensionCatalog catalog) {
        super("Postgres extension check failed");
        this.catalog = catalog;
    }

    @Override
    protected void doHealthCheck(Health.Builder builder) {
        Set<String> installed = catalog.installed(REQUIRED);
        List<String> missing =
                REQUIRED.stream().filter(name -> !installed.contains(name)).toList();
        if (missing.isEmpty()) {
            builder.up().withDetail("extensions", REQUIRED);
        } else {
            builder.down().withDetail("missing", missing);
        }
    }
}
