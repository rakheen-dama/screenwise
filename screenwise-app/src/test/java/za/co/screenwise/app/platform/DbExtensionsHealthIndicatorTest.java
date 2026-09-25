package za.co.screenwise.app.platform;

import static org.assertj.core.api.Assertions.assertThat;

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

    /** Reports as installed only the requested names it was given. */
    private static ExtensionCatalog catalogWith(String... installed) {
        Set<String> present = Set.of(installed);
        return names -> names.stream().filter(present::contains).collect(Collectors.toUnmodifiableSet());
    }

    @Test
    void upWhenEveryRequiredExtensionIsInstalled() {
        Health health = new DbExtensionsHealthIndicator(catalogWith("pg_trgm", "vector")).health();

        assertThat(health.getStatus()).isEqualTo(Status.UP);
        assertThat(health.getDetails()).containsEntry("extensions", List.of("pg_trgm", "vector"));
        assertThat(health.getDetails()).doesNotContainKey("missing");
    }

    @Test
    void downNamingTheMissingExtensionWhenOneIsAbsent() {
        Health health = new DbExtensionsHealthIndicator(catalogWith("pg_trgm")).health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsEntry("missing", List.of("vector"));
    }

    @Test
    void downNamingBothWhenNoneIsInstalled() {
        Health health = new DbExtensionsHealthIndicator(catalogWith()).health();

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

        new DbExtensionsHealthIndicator(recording).health();

        assertThat(asked).containsExactly("pg_trgm", "vector");
    }

    @Test
    void downWithoutTheDriverMessageWhenTheCatalogCannotBeQueried() {
        ExtensionCatalog failing = names -> {
            throw new IllegalStateException("Connection to db-host:5432 refused");
        };

        Health health = new DbExtensionsHealthIndicator(failing).health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        // Driver messages name hosts and users; they must not reach a health response.
        assertThat(health.getDetails()).containsExactly(Map.entry("error", "query failed"));
    }
}
