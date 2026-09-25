package za.co.screenwise.app.decision;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Persists decisions after the response, so the database never sits on the request path (ADR 0003).
 *
 * <p>{@link #submit} puts a decision on a bounded in-memory queue and never blocks. One thread
 * takes up to {@code batch-size} decisions at a time and inserts them in one transaction. Defined
 * behaviour, until T-034 decides durability:
 *
 * <ul>
 *   <li>Queue full: the new decision is dropped, counted as {@code screenwise.decisions.dropped}
 *       with {@code reason=queue_full}, and {@code submit} returns false. The client already has its
 *       answer; only the record is lost.
 *   <li>Write failed: the whole batch is dropped and counted with {@code reason=write_failed}; the
 *       writer carries on with the next batch. Nothing is retried.
 *   <li>Stopped: {@link #stop} writes what is queued before returning; later decisions are dropped
 *       with {@code reason=stopped}.
 *   <li>Process killed: everything queued is lost.
 * </ul>
 *
 * <p>Metrics: {@code screenwise.decisions.queue.depth} (gauge), {@code screenwise.decisions.write.lag}
 * (timer, submit to commit), {@code screenwise.decisions.written} (counter). Logs carry counts and
 * exception classes only: a driver's exception message can quote the inserted text.
 *
 * <p>A decision is readable through {@link #pending} from the moment it is submitted until its
 * batch commits or is dropped, so a client can fetch or deep-review it before the row exists.
 *
 * <p>Starts before the web server and stops after it, so no request finds it stopped.
 */
// SKELETON: completed by T-034 (durability decision, back-pressure, retries)
@Component
public final class DecisionWriter implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(DecisionWriter.class);

    // Below the web server's lifecycle phases, so this starts first and stops last.
    private static final int PHASE = SmartLifecycle.DEFAULT_PHASE - 4096;
    private static final Duration POLL = Duration.ofMillis(250);
    private static final Duration STOP_WAIT = Duration.ofSeconds(10);

    private final DecisionRepository repository;
    private final Clock clock;
    private final int batchSize;
    private final BlockingQueue<Queued> queue;
    private final Map<UUID, DecisionRecord> pending = new ConcurrentHashMap<>();
    private final io.micrometer.core.instrument.Clock meterClock;
    private final Counter written;
    private final Counter droppedFull;
    private final Counter droppedFailed;
    private final Counter droppedStopped;
    private final Timer lag;

    private volatile boolean stopped;
    private volatile @Nullable Thread drainer;

    DecisionWriter(
            DecisionRepository repository, DecisionWriterProperties properties, MeterRegistry meters, Clock clock) {
        this.repository = repository;
        this.clock = clock;
        this.batchSize = properties.batchSize();
        this.queue = new ArrayBlockingQueue<>(properties.queueCapacity());
        this.meterClock = meters.config().clock();
        this.written = meters.counter("screenwise.decisions.written");
        this.droppedFull = meters.counter("screenwise.decisions.dropped", "reason", "queue_full");
        this.droppedFailed = meters.counter("screenwise.decisions.dropped", "reason", "write_failed");
        this.droppedStopped = meters.counter("screenwise.decisions.dropped", "reason", "stopped");
        this.lag = meters.timer("screenwise.decisions.write.lag");
        meters.gauge("screenwise.decisions.queue.depth", queue, BlockingQueue::size);
    }

    /**
     * Queues {@code decision} for writing. Never blocks.
     *
     * @return false if the decision was dropped because the queue is full or the writer has stopped
     */
    public boolean submit(DecisionRecord decision) {
        if (stopped) {
            droppedStopped.increment();
            return false;
        }
        pending.put(decision.id(), decision);
        if (!queue.offer(new Queued(decision, meterClock.monotonicTime()))) {
            pending.remove(decision.id());
            // Counted, not logged: under overload a log line per drop would flood the log.
            droppedFull.increment();
            return false;
        }
        return true;
    }

    /** The decision with this id if it is queued or being written, whatever client it belongs to. */
    Optional<DecisionRecord> pending(UUID id) {
        return Optional.ofNullable(pending.get(id));
    }

    /**
     * Writes one batch of up to {@code batch-size} queued decisions, if any are queued.
     *
     * @return how many decisions were taken off the queue, written or dropped
     */
    int drainOnce() {
        List<Queued> batch = new ArrayList<>(batchSize);
        queue.drainTo(batch, batchSize);
        if (!batch.isEmpty()) {
            write(batch);
        }
        return batch.size();
    }

    private void write(List<Queued> batch) {
        try {
            repository.insert(batch.stream().map(Queued::decision).toList());
        } catch (RuntimeException e) {
            forget(batch);
            droppedFailed.increment(batch.size());
            log.warn(
                    "Decision batch of {} dropped: {}",
                    batch.size(),
                    e.getClass().getName());
            return;
        }
        // Only after the commit, so there is no moment when a decision is in neither place.
        forget(batch);
        long now = meterClock.monotonicTime();
        for (Queued queued : batch) {
            lag.record(now - queued.submittedNanos(), TimeUnit.NANOSECONDS);
        }
        written.increment(batch.size());
    }

    private void forget(List<Queued> batch) {
        for (Queued queued : batch) {
            pending.remove(queued.decision().id());
        }
    }

    private void drainUntilStopped() {
        while (!stopped) {
            try {
                Queued first = queue.poll(POLL.toMillis(), TimeUnit.MILLISECONDS);
                if (first != null) {
                    List<Queued> batch = new ArrayList<>(batchSize);
                    batch.add(first);
                    queue.drainTo(batch, batchSize - 1);
                    write(batch);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /** Ensures this month's and next month's partitions exist, then starts the drain thread. */
    @Override
    public void start() {
        repository.ensurePartitions(LocalDate.now(clock));
        stopped = false;
        drainer = Thread.ofPlatform().name("decision-writer").daemon().start(this::drainUntilStopped);
    }

    /** Stops the drain thread, then writes whatever is still queued on the calling thread. */
    @Override
    public void stop() {
        stopped = true;
        Thread thread = drainer;
        if (thread != null) {
            try {
                if (!thread.join(STOP_WAIT)) {
                    log.warn("Decision writer thread did not stop within {}", STOP_WAIT);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            drainer = null;
        }
        while (drainOnce() > 0) {
            // A batch at a time until the queue is empty; failures are counted, not retried.
        }
    }

    @Override
    public boolean isRunning() {
        return drainer != null;
    }

    @Override
    public int getPhase() {
        return PHASE;
    }

    private record Queued(DecisionRecord decision, long submittedNanos) {}
}
