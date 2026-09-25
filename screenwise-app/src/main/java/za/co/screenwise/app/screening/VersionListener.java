package za.co.screenwise.app.screening;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import javax.sql.DataSource;
import org.jspecify.annotations.Nullable;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Listens on the {@code screenwise_versions} channel and calls {@code onChange} for every
 * notification, and once after every (re)connect so a change missed while disconnected is caught.
 * Holds one pooled connection for as long as it runs. On any error it releases the connection and
 * reconnects after a fixed delay; the fallback poll covers the gap.
 */
// SKELETON: completed by T-032 (reconnect with backoff, listener metrics)
final class VersionListener {

    static final String CHANNEL = "screenwise_versions";

    private static final Logger log = LoggerFactory.getLogger(VersionListener.class);
    // How long one wait for notifications lasts; bounds how long stop() waits.
    private static final int WAIT_MILLIS = 1000;

    private final DataSource dataSource;
    private final Duration reconnectDelay;
    private final Runnable onChange;
    private volatile boolean running;
    private @Nullable Thread thread;

    VersionListener(DataSource dataSource, Duration reconnectDelay, Runnable onChange) {
        this.dataSource = dataSource;
        this.reconnectDelay = reconnectDelay;
        this.onChange = onChange;
    }

    synchronized void start() {
        running = true;
        thread = Thread.ofPlatform().name("snapshot-listener").daemon().start(this::listenUntilStopped);
    }

    synchronized void stop() {
        running = false;
        Thread current = thread;
        if (current != null) {
            current.interrupt();
            try {
                current.join(Duration.ofMillis(WAIT_MILLIS * 3L));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            thread = null;
        }
    }

    private void listenUntilStopped() {
        while (running) {
            try {
                listen();
            } catch (SQLException | RuntimeException e) {
                if (!running) {
                    return;
                }
                log.warn(
                        "Snapshot version listener lost its connection: {}",
                        e.getClass().getName());
                log.debug("Snapshot version listener failure", e);
            }
            if (!pause()) {
                return;
            }
        }
    }

    private void listen() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            PGConnection postgres = connection.unwrap(PGConnection.class);
            try (Statement statement = connection.createStatement()) {
                statement.execute("LISTEN " + CHANNEL);
            }
            try {
                onChange.run();
                while (running) {
                    PGNotification[] notifications = postgres.getNotifications(WAIT_MILLIS);
                    if (notifications != null && notifications.length > 0) {
                        onChange.run();
                    }
                }
            } finally {
                unlisten(connection);
            }
        }
    }

    /** The connection goes back to the pool; it must not keep collecting notifications there. */
    private static void unlisten(Connection connection) {
        try (Statement statement = connection.createStatement()) {
            statement.execute("UNLISTEN *");
        } catch (SQLException e) {
            // A broken connection is evicted by the pool; nothing is left listening.
        }
    }

    /** Waits before reconnecting; false if stopped meanwhile. */
    private boolean pause() {
        try {
            Thread.sleep(reconnectDelay);
            return running;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
