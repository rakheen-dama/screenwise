package za.co.screenwise.app.platform;

import java.util.Collection;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Reads {@code pg_extension} through {@link JdbcClient} with a bound {@code IN} list. */
@Component
class JdbcExtensionCatalog implements ExtensionCatalog {

    private final JdbcClient jdbc;

    JdbcExtensionCatalog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Set<String> installed(Collection<String> names) {
        return Set.copyOf(jdbc.sql("select extname from pg_extension where extname in (:names)")
                .param("names", names)
                .query(String.class)
                .list());
    }
}
