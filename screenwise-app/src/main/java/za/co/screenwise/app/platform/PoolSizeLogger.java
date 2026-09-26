package za.co.screenwise.app.platform;

import com.zaxxer.hikari.HikariDataSource;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Logs the connection pool's size once at start-up, so an operator reading the log can check it
 * against the accounting in {@code application.yml}: the decision writer, health checks, the
 * console and the reload's transaction share the pool; the version listener connects outside it.
 */
@Component
class PoolSizeLogger implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PoolSizeLogger.class);

    private final DataSource dataSource;

    PoolSizeLogger(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void run(ApplicationArguments args) {
        log.info(describe(dataSource));
    }

    static String describe(DataSource dataSource) {
        if (dataSource instanceof HikariDataSource hikari) {
            return "Connection pool: " + hikari.getMaximumPoolSize()
                    + " connections at most (writer, health checks, console, reloads); the version listener connects outside it";
        }
        return "Connection pool: " + dataSource.getClass().getSimpleName() + ", size not reported";
    }
}
