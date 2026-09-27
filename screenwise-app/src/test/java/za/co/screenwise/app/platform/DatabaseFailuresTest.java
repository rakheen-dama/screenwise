package za.co.screenwise.app.platform;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.transaction.CannotCreateTransactionException;

class DatabaseFailuresTest {

    @Test
    void onlyAnUnreachableDatabaseCountsAsWorthRetrying() {
        assertThat(DatabaseFailures.unreachable(new CannotGetJdbcConnectionException("down")))
                .isTrue();
        assertThat(DatabaseFailures.unreachable(new QueryTimeoutException("slow")))
                .isTrue();
        assertThat(DatabaseFailures.unreachable(new RecoverableDataAccessException("reconnect")))
                .isTrue();
        assertThat(DatabaseFailures.unreachable(new CannotCreateTransactionException("no connection")))
                .isTrue();
        assertThat(DatabaseFailures.unreachable(new DataIntegrityViolationException("bad row")))
                .isFalse();
        assertThat(DatabaseFailures.unreachable(new IllegalStateException("bug")))
                .isFalse();
    }
}
