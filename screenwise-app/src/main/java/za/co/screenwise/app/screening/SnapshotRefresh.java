package za.co.screenwise.app.screening;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.Properties;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.context.SmartLifecycle;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.stereotype.Component;
import za.co.screenwise.app.platform.Backoff;

/**
 * Runs every snapshot reload on one background thread, never a request thread: on each version
 * notification, and on a fixed poll as the fallback for notifications missed while the listener
 * was disconnected. A check requested while one is already queued is dropped: the queued one will
 * see the same version, so nothing is lost and a database outage cannot pile up checks.
 *
 * <p>The listener connects outside the pool, through a plain driver data source built from the same
 * properties: a pooled connection held for life would be invisible to the pool's lifetime rules and
 * would wait the pool's connection timeout on every reconnect.
 */
@Component
class SnapshotRefresh implements SmartLifecycle {

    private final SnapshotReloader reloader;
    private final SnapshotProperties properties;
    private final DataSource listenerDataSource;
    private final MeterRegistry meters;
    private final AtomicBoolean checkQueued = new AtomicBoolean();
    private @Nullable ScheduledExecutorService executor;
    private @Nullable VersionListener listener;
    private @Nullable ScheduledFuture<?> poller;

    @Autowired
    SnapshotRefresh(
            SnapshotReloader reloader,
            SnapshotProperties properties,
            DataSourceProperties dataSourceProperties,
            MeterRegistry meters) {
        this(reloader, properties, listenerDataSource(dataSourceProperties, properties.pollInterval()), meters);
    }

    SnapshotRefresh(
            SnapshotReloader reloader,
            SnapshotProperties properties,
            DataSource listenerDataSource,
            MeterRegistry meters) {
        this.reloader = reloader;
        this.properties = properties;
        this.listenerDataSource = listenerDataSource;
        this.meters = meters;
    }

    /**
     * The listener's own connection: same URL and credentials as the pool, no pooling, and a socket
     * timeout of half the poll interval (at least two seconds) so a read on a half-open socket fails
     * instead of blocking until the kernel gives up on retransmits. Options set under
     * {@code spring.datasource.hikari.*} do not reach it; connection options belong in the URL.
     */
    static SimpleDriverDataSource listenerDataSource(DataSourceProperties properties, Duration pollInterval) {
        SimpleDriverDataSource dataSource = properties
                .initializeDataSourceBuilder()
                .type(SimpleDriverDataSource.class)
                .build();
        long socketTimeoutSeconds = Math.max(2, pollInterval.toSeconds() / 2);
        Properties options = new Properties();
        options.setProperty("socketTimeout", Long.toString(socketTimeoutSeconds));
        options.setProperty("tcpKeepAlive", "true");
        dataSource.setConnectionProperties(options);
        return dataSource;
    }

    @Override
    public synchronized void start() {
        checkQueued.set(false);
        ScheduledExecutorService reloads = Executors.newSingleThreadScheduledExecutor(
                Thread.ofPlatform().name("snapshot-reload").daemon().factory());
        long poll = properties.pollInterval().toMillis();
        poller = reloads.scheduleWithFixedDelay(reloader::reloadIfChanged, poll, poll, TimeUnit.MILLISECONDS);
        Backoff backoff =
                new Backoff(properties.reconnectDelay(), properties.reconnectMaxDelay(), ThreadLocalRandom.current());
        VersionListener versions = new VersionListener(
                listenerDataSource, backoff, properties.pollInterval(), () -> queueCheck(reloads), meters);
        versions.start();
        executor = reloads;
        listener = versions;
    }

    private void queueCheck(ScheduledExecutorService reloads) {
        if (checkQueued.compareAndSet(false, true)) {
            reloads.execute(() -> {
                checkQueued.set(false);
                reloader.reloadIfChanged();
            });
        }
    }

    @Override
    public synchronized void stop() {
        if (listener != null) {
            listener.stop();
            listener = null;
        }
        if (poller != null) {
            poller.cancel(false);
            poller = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    @Override
    public synchronized boolean isRunning() {
        return executor != null;
    }
}
