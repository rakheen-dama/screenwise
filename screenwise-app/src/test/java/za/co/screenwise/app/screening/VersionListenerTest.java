package za.co.screenwise.app.screening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import za.co.screenwise.app.platform.Backoff;

/** The JDBC boundary is mocked; the real LISTEN/NOTIFY path is proven against prof-test. */
class VersionListenerTest {

    private final DataSource dataSource = mock(DataSource.class);
    private final Connection connection = mock(Connection.class);
    private final PGConnection postgres = mock(PGConnection.class);
    private final Statement statement = mock(Statement.class);
    private final AtomicInteger changes = new AtomicInteger();
    private final MeterRegistry meters = new SimpleMeterRegistry();
    private final RecordingBackoff backoff = new RecordingBackoff();
    private final VersionListener listener =
            new VersionListener(dataSource, backoff, Duration.ofHours(1), changes::incrementAndGet, meters);

    @AfterEach
    void stop() {
        listener.stop();
    }

    private void connectionListens() throws SQLException {
        when(connection.unwrap(PGConnection.class)).thenReturn(postgres);
        when(connection.createStatement()).thenReturn(statement);
    }

    private double reconnects() {
        return meters.counter("screenwise.snapshot.listener.reconnects").count();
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
        assertThat(reconnects()).isZero();
        assertThat(backoff.resets.get()).isEqualTo(1);
    }

    @Test
    void reconnectsAfterARefusedConnectionWithABackoffWaitAndChecksAgain() throws SQLException {
        when(dataSource.getConnection())
                .thenThrow(new SQLException("connection refused"))
                .thenThrow(new SQLException("connection refused"))
                .thenReturn(connection);
        connectionListens();
        when(postgres.getNotifications(anyInt())).thenReturn(new PGNotification[0]);

        listener.start();

        await().atMost(Duration.ofSeconds(5)).until(() -> changes.get() == 1);
        assertThat(reconnects()).isEqualTo(2.0);
        assertThat(backoff.delaysAsked.get()).isEqualTo(2);
        assertThat(backoff.resets.get()).isEqualTo(1);
    }

    @Test
    void aConnectionLostMidListenIsReplacedAndTheMissedWindowIsChecked() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);
        connectionListens();
        when(postgres.getNotifications(anyInt()))
                .thenReturn(new PGNotification[0])
                .thenThrow(new RuntimeException("socket closed"))
                .thenReturn(new PGNotification[0]);

        listener.start();

        // Once for the first connect, once after the reconnect.
        await().atMost(Duration.ofSeconds(5)).until(() -> changes.get() == 2);
        assertThat(reconnects()).isEqualTo(1.0);
        assertThat(backoff.resets.get()).isEqualTo(2);
        verify(statement, atLeast(1)).execute("UNLISTEN *");
    }

    @Test
    void aKeepaliveRoundTripRunsOnTheListeningConnectionAndItsFailureReconnects() throws SQLException {
        VersionListener quick =
                new VersionListener(dataSource, backoff, Duration.ofMillis(1), changes::incrementAndGet, meters);
        when(dataSource.getConnection()).thenReturn(connection);
        connectionListens();
        when(postgres.getNotifications(anyInt())).thenReturn(new PGNotification[0]);
        when(statement.execute("SELECT 1")).thenReturn(true).thenThrow(new SQLException("socket closed"));

        quick.start();
        try {
            // The first keepalive passes, every later one fails, so the listener reconnects and checks again.
            await().atMost(Duration.ofSeconds(5)).until(() -> changes.get() >= 2);
            assertThat(reconnects()).isGreaterThanOrEqualTo(1.0);
        } finally {
            quick.stop();
        }
    }

    @Test
    void aLostConnectionIsLoggedByExceptionClassOnlyNeverItsMessage() throws SQLException {
        ch.qos.logback.classic.Logger logger =
                (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(VersionListener.class);
        ListAppender<ILoggingEvent> captured = new ListAppender<>();
        captured.start();
        logger.addAppender(captured);
        try {
            when(dataSource.getConnection())
                    .thenThrow(new SQLException("FATAL: password authentication failed for user zzsecret"))
                    .thenReturn(connection);
            connectionListens();
            when(postgres.getNotifications(anyInt())).thenReturn(new PGNotification[0]);

            listener.start();
            await().atMost(Duration.ofSeconds(5)).until(() -> changes.get() == 1);

            assertThat(captured.list)
                    .filteredOn(event -> event.getLevel().isGreaterOrEqual(Level.WARN))
                    .singleElement()
                    .satisfies(event -> assertThat(event.getFormattedMessage())
                            .contains("java.sql.SQLException")
                            .doesNotContain("zzsecret")
                            .doesNotContain("password"));
        } finally {
            logger.detachAppender(captured);
        }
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

    /** Tiny real waits, so the tests stay fast, and a record of what the listener asked. */
    private static final class RecordingBackoff extends Backoff {

        final AtomicInteger delaysAsked = new AtomicInteger();
        final AtomicInteger resets = new AtomicInteger();

        RecordingBackoff() {
            super(Duration.ofMillis(5), Duration.ofMillis(20), new Random(1));
        }

        @Override
        public Duration nextDelay() {
            Duration delay = super.nextDelay();
            delaysAsked.incrementAndGet();
            return delay;
        }

        @Override
        public void reset() {
            super.reset();
            resets.incrementAndGet();
        }
    }
}
