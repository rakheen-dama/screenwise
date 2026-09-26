package za.co.screenwise.app.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.zaxxer.hikari.HikariDataSource;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

class PoolSizeLoggerTest {

    @Test
    void reportsTheMaximumPoolSizeOfAHikariPoolWithoutStartingIt() {
        // Never started: no URL, no connection; the setter alone is enough for the number.
        try (HikariDataSource pool = new HikariDataSource()) {
            pool.setMaximumPoolSize(7);

            assertThat(PoolSizeLogger.describe(pool))
                    .startsWith("Connection pool: 7 connections at most")
                    .contains("listener connects outside it");
        }
    }

    @Test
    void namesAnyOtherDataSourceWithoutASize() {
        DataSource other = mock(DataSource.class);

        assertThat(PoolSizeLogger.describe(other)).contains("size not reported");
    }
}
