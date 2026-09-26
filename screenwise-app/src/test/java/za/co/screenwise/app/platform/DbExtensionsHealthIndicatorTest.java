package za.co.screenwise.app.platform;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;

class DbExtensionsHealthIndicatorTest {

    private static final Instant T0 = Instant.parse("2026-09-26T09:00:00Z");

    private final MutableClock clock = new MutableClock();

    private DbExtensionsHealthIndicator indicator(ExtensionCatalog catalog) {
        return new DbExtensionsHealthIndicator(catalog, clock);
    }

    /** Counts queries and answers as {@code installed} says at the time. */
    private static final class CountingCatalog implements ExtensionCatalog {
        int queries;
        Set<String> installed = Set.of("pg_trgm", "vector");

        @Override
        public Set<String> installed(Collection<String> names) {
            queries++;
            return installed;
        }
    }

    private static final class MutableClock extends Clock {
        Instant now = T0;

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void probesWithinTheCachePeriodReuseTheLastAnswerWithoutQuerying() {
        var catalog = new CountingCatalog();
        var indicator = indicator(catalog);

        indicator.health();
        clock.now = T0.plus(DbExtensionsHealthIndicator.CACHE_FOR).minusMillis(1);
        catalog.installed = Set.of();
        Health cached = indicator.health();

        assertThat(catalog.queries).isEqualTo(1);
        assertThat(cached.getStatus()).isEqualTo(Status.UP);
    }

    @Test
    void theCatalogIsQueriedAgainOnceTheCachePeriodHasPassed() {
        var catalog = new CountingCatalog();
        var indicator = indicator(catalog);

        indicator.health();
        clock.now = T0.plus(DbExtensionsHealthIndicator.CACHE_FOR);
        catalog.installed = Set.of("pg_trgm");
        Health fresh = indicator.health();

        assertThat(catalog.queries).isEqualTo(2);
        assertThat(fresh.getStatus()).isEqualTo(Status.DOWN);
    }

    @Test
    void theCachePeriodIsAFewSeconds() {
        assertThat(DbExtensionsHealthIndicator.CACHE_FOR).isBetween(Duration.ofSeconds(1), Duration.ofSeconds(10));
    }

    /** Reports as installed only the requested names it was given. */
    private static ExtensionCatalog catalogWith(String... installed) {
        Set<String> present = Set.of(installed);
        return names -> names.stream().filter(present::contains).collect(Collectors.toUnmodifiableSet());
    }

    @Test
    void upWhenEveryRequiredExtensionIsInstalled() {
        Health health = indicator(catalogWith("pg_trgm", "vector")).health();

        assertThat(health.getStatus()).isEqualTo(Status.UP);
        assertThat(health.getDetails()).containsEntry("extensions", List.of("pg_trgm", "vector"));
        assertThat(health.getDetails()).doesNotContainKey("missing");
    }

    @Test
    void downNamingTheMissingExtensionWhenOneIsAbsent() {
        Health health = indicator(catalogWith("pg_trgm")).health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsEntry("missing", List.of("vector"));
    }

    @Test
    void downNamingBothWhenNoneIsInstalled() {
        Health health = indicator(catalogWith()).health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsEntry("missing", List.of("pg_trgm", "vector"));
    }

    @Test
    void asksTheCatalogOnlyForTheRequiredExtensions() {
        var asked = new ArrayList<String>();
        ExtensionCatalog recording = (Collection<String> names) -> {
            asked.addAll(names);
            return Set.copyOf(names);
        };

        indicator(recording).health();

        assertThat(asked).containsExactly("pg_trgm", "vector");
    }

    @Test
    void downWithoutTheDriverMessageWhenTheCatalogCannotBeQueried() {
        ExtensionCatalog failing = names -> {
            throw new IllegalStateException("Connection to db-host:5432 refused");
        };

        Health health = indicator(failing).health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        // Driver messages name hosts and users; they must not reach a health response.
        assertThat(health.getDetails()).containsExactly(Map.entry("error", "query failed"));
    }
}
