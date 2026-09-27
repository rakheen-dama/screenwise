package za.co.screenwise.app.screening;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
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
import za.co.screenwise.app.platform.Backoff;

/**
 * Listens on the {@code screenwise_versions} channel and calls {@code onChange} for every
 * notification, and once after every (re)connect so a change missed while disconnected is caught.
 * Holds one connection for as long as it runs; the caller gives it a data source outside the pool,
 * so the pool's lifetime rules and connection timeout do not apply to it. On any error it releases
 * the connection and reconnects after a {@link Backoff} wait, reset once {@code LISTEN} succeeds; the
 * fallback poll covers the gap. A {@code SELECT 1} every {@code keepalive} proves the connection is
 * still open, because a half-open socket never delivers a notification and never errors on its own;
 * the caller's data source sets a socket timeout, so that round trip fails within it rather than
 * when the kernel stops retransmitting.
 *
 * <p>Metric: {@code screenwise.snapshot.listener.reconnects}, one per failed or lost connection.
 */
final class VersionListener {

    static final String CHANNEL = "screenwise_versions";

    private static final Logger log = LoggerFactory.getLogger(VersionListener.class);
    // How long one wait for notifications lasts; bounds how long stop() waits.
    private static final int WAIT_MILLIS = 1000;

    private final DataSource dataSource;
    private final Backoff backoff;
    private final long keepaliveMillis;
    private final Runnable onChange;
    private final Counter reconnects;
    private volatile boolean running;
    private @Nullable Thread thread;

    VersionListener(
            DataSource dataSource, Backoff backoff, Duration keepalive, Runnable onChange, MeterRegistry meters) {
        this.dataSource = dataSource;
        this.backoff = backoff;
        this.keepaliveMillis = keepalive.toMillis();
        this.onChange = onChange;
        this.reconnects = meters.counter("screenwise.snapshot.listener.reconnects");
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
                reconnects.increment();
                Duration wait = backoff.nextDelay();
                log.warn(
                        "Snapshot version listener lost its connection ({}); reconnecting in {} ms",
                        e.getClass().getName(),
                        wait.toMillis());
                log.debug("Snapshot version listener failure", e);
                if (!pause(wait)) {
                    return;
                }
            }
        }
    }

    private void listen() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            PGConnection postgres = connection.unwrap(PGConnection.class);
            try (Statement statement = connection.createStatement()) {
                statement.execute("LISTEN " + CHANNEL);
            }
            backoff.reset();
            try {
                onChange.run();
                long lastKeepalive = System.nanoTime();
                while (running) {
                    PGNotification[] notifications = postgres.getNotifications(WAIT_MILLIS);
                    if (notifications != null && notifications.length > 0) {
                        onChange.run();
                    }
                    if (System.nanoTime() - lastKeepalive >= keepaliveMillis * 1_000_000L) {
                        keepalive(connection);
                        lastKeepalive = System.nanoTime();
                    }
                }
            } finally {
                unlisten(connection);
            }
        }
    }

    /** A round trip on the listening connection; a dead socket fails here, within the socket timeout. */
    private static void keepalive(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("SELECT 1");
        }
    }

    /** A connection that is closed must not be left listening, in case it is ever reused. */
    private static void unlisten(Connection connection) {
        try (Statement statement = connection.createStatement()) {
            statement.execute("UNLISTEN *");
        } catch (SQLException e) {
            // A broken connection is closed anyway; nothing is left listening.
        }
    }

    /** Waits before reconnecting; false if stopped meanwhile. */
    private boolean pause(Duration wait) {
        try {
            Thread.sleep(wait);
            return running;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
