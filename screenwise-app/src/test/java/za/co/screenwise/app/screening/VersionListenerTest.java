package za.co.screenwise.app.screening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;

/** The JDBC boundary is mocked; the real LISTEN/NOTIFY path is proven against prof-test. */
class VersionListenerTest {

    private final DataSource dataSource = mock(DataSource.class);
    private final Connection connection = mock(Connection.class);
    private final PGConnection postgres = mock(PGConnection.class);
    private final Statement statement = mock(Statement.class);
    private final AtomicInteger changes = new AtomicInteger();
    private final VersionListener listener =
            new VersionListener(dataSource, Duration.ofMillis(10), changes::incrementAndGet);

    @AfterEach
    void stop() {
        listener.stop();
    }

    private void connectionListens() throws SQLException {
        when(connection.unwrap(PGConnection.class)).thenReturn(postgres);
        when(connection.createStatement()).thenReturn(statement);
    }

    @Test
    void listensOnTheVersionChannelAndReportsEachNotification() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);
        connectionListens();
        when(postgres.getNotifications(anyInt()))
                .thenReturn(new PGNotification[] {mock(PGNotification.class)})
                .thenReturn(new PGNotification[0]);

        listener.start();

        // Once on connect, once for the notification.
        await().atMost(Duration.ofSeconds(5)).until(() -> changes.get() == 2);
        verify(statement).execute("LISTEN screenwise_versions");
    }

    @Test
    void reconnectsAfterLosingTheConnectionAndChecksAgain() throws SQLException {
        when(dataSource.getConnection())
                .thenThrow(new SQLException("connection refused"))
                .thenReturn(connection);
        connectionListens();
        when(postgres.getNotifications(anyInt())).thenReturn(new PGNotification[0]);

        listener.start();

        await().atMost(Duration.ofSeconds(5)).until(() -> changes.get() == 1);
    }

    @Test
    void stopReleasesTheConnectionWithoutLeavingItListening() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);
        connectionListens();
        when(postgres.getNotifications(anyInt())).thenReturn(new PGNotification[0]);
        listener.start();
        await().atMost(Duration.ofSeconds(5)).until(() -> changes.get() == 1);

        listener.stop();

        verify(statement).execute("UNLISTEN *");
        verify(connection).close();
        assertThat(changes.get()).isEqualTo(1);
    }
}
