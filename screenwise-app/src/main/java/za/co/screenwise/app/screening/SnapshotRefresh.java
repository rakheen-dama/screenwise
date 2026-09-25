package za.co.screenwise.app.screening;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.jspecify.annotations.Nullable;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Runs every snapshot reload on one background thread, never a request thread: on each version
 * notification, and on a fixed poll as the fallback for notifications missed while the listener
 * was disconnected.
 */
@Component
class SnapshotRefresh implements SmartLifecycle {

    private final SnapshotReloader reloader;
    private final SnapshotProperties properties;
    private final DataSource dataSource;
    private @Nullable ScheduledExecutorService executor;
    private @Nullable VersionListener listener;
    private @Nullable ScheduledFuture<?> poller;

    SnapshotRefresh(SnapshotReloader reloader, SnapshotProperties properties, DataSource dataSource) {
        this.reloader = reloader;
        this.properties = properties;
        this.dataSource = dataSource;
    }

    @Override
    public synchronized void start() {
        ScheduledExecutorService reloads = Executors.newSingleThreadScheduledExecutor(
                Thread.ofPlatform().name("snapshot-reload").daemon().factory());
        long poll = properties.pollInterval().toMillis();
        poller = reloads.scheduleWithFixedDelay(reloader::reloadIfChanged, poll, poll, TimeUnit.MILLISECONDS);
        VersionListener versions = new VersionListener(
                dataSource, properties.reconnectDelay(), () -> reloads.execute(reloader::reloadIfChanged));
        versions.start();
        executor = reloads;
        listener = versions;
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
