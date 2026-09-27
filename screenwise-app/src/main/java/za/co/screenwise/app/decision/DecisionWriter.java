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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import za.co.screenwise.app.platform.Backoff;
import za.co.screenwise.app.platform.DatabaseFailures;

/**
 * Persists decisions after the response, so the database never sits on the request path (ADR 0003,
 * ADR 0011).
 *
 * <p>{@link #submit} puts a decision on a bounded in-memory queue and never blocks. One thread
 * takes up to {@code batch-size} decisions at a time and inserts them in one transaction.
 *
 * <ul>
 *   <li>Queue full: {@code submit} refuses the decision and counts it as {@code
 *       screenwise.decisions.dropped} with {@code reason=queue_full}; the caller answers 503, so no
 *       decision is answered without a record.
 *   <li>Database unreachable ({@link DatabaseFailures#unreachable}): the batch stays and is retried with capped
 *       exponential backoff for as long as the writer runs, each retry counted as {@code
 *       screenwise.decisions.write.retries}.
 *   <li>Any other failure: the batch is written one decision at a time, and a decision that fails
 *       alone is dropped with {@code reason=write_failed}, so one bad row cannot block the queue.
 *   <li>Stopped: {@link #stop} writes what is queued within {@code stop-timeout}; what the database
 *       does not take by then, and decisions submitted later, are dropped with {@code reason=stopped}.
 *   <li>Process killed: everything queued is lost.
 * </ul>
 *
 * <p>Metrics: {@code screenwise.decisions.queue.depth} (gauge), {@code screenwise.decisions.write.lag}
 * (timer, submit to commit), {@code screenwise.decisions.written} (counter). Logs carry counts and
 * exception classes only: a driver's exception message can quote the inserted text.
 *
 * <p>A decision is readable through {@link #pending} from the moment it is submitted until its
 * batch commits or it is dropped, so a client can fetch it before the row exists; {@link
 * #awaitWritten} lets a caller that must not act before the row exists wait for it.
 *
 * <p>Starts before the web server and stops after it, so no request finds it stopped.
 */
@Component
public final class DecisionWriter implements SmartLifecycle {

    /** Where a decision stands for {@link #awaitWritten}. */
    enum WriteState {
        /** The row committed while the caller waited. */
        WRITTEN,
        /** The decision was dropped and has no row. */
        DROPPED,
        /** Not held by this writer: written earlier, never submitted here, or unknown. */
        NOT_PENDING,
        /** Still queued or being written when the wait ran out. */
        STILL_PENDING
    }

    private static final Logger log = LoggerFactory.getLogger(DecisionWriter.class);

    // Below the web server's lifecycle phases, so this starts first and stops last.
    private static final int PHASE = SmartLifecycle.DEFAULT_PHASE - 4096;
    private static final Duration POLL = Duration.ofMillis(250);

    private final DecisionRepository repository;
    private final Clock clock;
    private final DecisionWriterProperties properties;
    private final BlockingQueue<Queued> queue;
    private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();
    private final io.micrometer.core.instrument.Clock meterClock;
    private final Counter written;
    private final Counter retries;
    private final Counter droppedFull;
    private final Counter droppedFailed;
    private final Counter droppedStopped;
    private final Timer lag;

    private volatile boolean stopped;
    // System.nanoTime() after which a stopping writer stops retrying; meaningful only once stopped.
    private volatile long stopDeadlineNanos;
    private volatile @Nullable Thread drainer;

    DecisionWriter(
            DecisionRepository repository, DecisionWriterProperties properties, MeterRegistry meters, Clock clock) {
        this.repository = repository;
        this.clock = clock;
        this.properties = properties;
        this.queue = new ArrayBlockingQueue<>(properties.queueCapacity());
        this.meterClock = meters.config().clock();
        this.written = meters.counter("screenwise.decisions.written");
        this.retries = meters.counter("screenwise.decisions.write.retries");
        this.droppedFull = meters.counter("screenwise.decisions.dropped", "reason", "queue_full");
        this.droppedFailed = meters.counter("screenwise.decisions.dropped", "reason", "write_failed");
        this.droppedStopped = meters.counter("screenwise.decisions.dropped", "reason", "stopped");
        this.lag = meters.timer("screenwise.decisions.write.lag");
        meters.gauge("screenwise.decisions.queue.depth", queue, BlockingQueue::size);
    }

    /**
     * Queues {@code decision} for writing. Never blocks. A decision whose id is already pending (an
     * idempotent replay, ADR 0011) is accepted without being queued again.
     *
     * @return false if the decision was refused because the queue is full or the writer has stopped
     */
    public boolean submit(DecisionRecord decision) {
        if (stopped) {
            droppedStopped.increment();
            return false;
        }
        Pending entry = new Pending(decision, new CompletableFuture<>(), new CompletableFuture<>());
        Pending earlier = pending.putIfAbsent(decision.id(), entry);
        if (earlier != null) {
            // The earlier submit may still be offering to the queue; its answer is this one's. It
            // completes within that submit's non-blocking offer, so this never waits long.
            return earlier.accepted().join();
        }
        boolean accepted = false;
        try {
            accepted = queue.offer(new Queued(entry, meterClock.monotonicTime()));
        } finally {
            if (!accepted) {
                pending.remove(decision.id(), entry);
                entry.done().complete(WriteState.DROPPED);
                // Counted, not logged: under overload a log line per refusal would flood the log.
                droppedFull.increment();
            }
            // Always answered, so a replay waiting on it can never wait forever.
            entry.accepted().complete(accepted);
        }
        return accepted;
    }

    /** The decision with this id if it is queued or being written, whatever client it belongs to. */
    Optional<DecisionRecord> pending(UUID id) {
        return Optional.ofNullable(pending.get(id)).map(Pending::decision);
    }

    /** Waits up to {@code timeout} for a pending decision's row to commit or the decision to be dropped. */
    WriteState awaitWritten(UUID id, Duration timeout) {
        Pending entry = pending.get(id);
        if (entry == null) {
            return WriteState.NOT_PENDING;
        }
        try {
            return entry.done().get(timeout.toNanos(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException e) {
            return WriteState.STILL_PENDING;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return WriteState.STILL_PENDING;
        } catch (ExecutionException e) {
            // Never completed exceptionally; treated as not written.
            return WriteState.DROPPED;
        }
    }

    /**
     * Writes one batch of up to {@code batch-size} queued decisions, if any are queued, retrying while
     * the database is unreachable.
     *
     * @return how many decisions were taken off the queue, written or dropped
     */
    int drainOnce() {
        List<Queued> batch = new ArrayList<>(properties.batchSize());
        queue.drainTo(batch, properties.batchSize());
        if (!batch.isEmpty()) {
            write(batch);
        }
        return batch.size();
    }

    private void write(List<Queued> batch) {
        if (insertRetrying(batch)) {
            return;
        }
        if (batch.size() == 1) {
            drop(batch, droppedFailed);
            return;
        }
        // Not the database being away but something in the batch: find the decisions that fail alone.
        for (Queued queued : batch) {
            if (!insertRetrying(List.of(queued))) {
                drop(List.of(queued), droppedFailed);
            }
        }
    }

    /**
     * Inserts {@code batch}, retrying while the database is unreachable. Returns false on any other
     * failure. A stopping writer past its deadline drops the batch as stopped and returns true.
     */
    private boolean insertRetrying(List<Queued> batch) {
        Backoff backoff = null;
        while (true) {
            if (pastStopDeadline()) {
                // Another attempt against a database that is away could block for the socket timeout.
                drop(batch, droppedStopped);
                return true;
            }
            try {
                repository.insert(batch.stream().map(Queued::decision).toList());
                succeeded(batch);
                return true;
            } catch (RuntimeException e) {
                if (!DatabaseFailures.unreachable(e)) {
                    log.warn(
                            "Decision batch of {} failed: {}",
                            batch.size(),
                            e.getClass().getName());
                    return false;
                }
                if (backoff == null) {
                    backoff =
                            new Backoff(properties.retryInitial(), properties.retryMax(), ThreadLocalRandom.current());
                    log.warn(
                            "Decision batch of {} not written, retrying: {}",
                            batch.size(),
                            e.getClass().getName());
                }
                retries.increment();
                if (!sleep(backoff.nextDelay())) {
                    drop(batch, droppedStopped);
                    return true;
                }
            }
        }
    }

    /**
     * Sleeps {@code delay} in short slices, so a stop cuts it short. Returns false if the writer is
     * stopping and past its deadline, or the thread was interrupted.
     */
    private boolean sleep(Duration delay) {
        long until = System.nanoTime() + delay.toNanos();
        try {
            for (long left = delay.toNanos(); left > 0; left = until - System.nanoTime()) {
                if (pastStopDeadline()) {
                    return false;
                }
                Thread.sleep(Duration.ofNanos(Math.min(left, POLL.toNanos())));
            }
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private boolean pastStopDeadline() {
        return stopped && System.nanoTime() - stopDeadlineNanos >= 0;
    }

    private void succeeded(List<Queued> batch) {
        // Only after the commit, so there is no moment when a decision is in neither place.
        long now = meterClock.monotonicTime();
        for (Queued queued : batch) {
            lag.record(now - queued.submittedNanos(), TimeUnit.NANOSECONDS);
            finish(queued, WriteState.WRITTEN);
        }
        written.increment(batch.size());
    }

    private void drop(List<Queued> batch, Counter reason) {
        for (Queued queued : batch) {
            finish(queued, WriteState.DROPPED);
        }
        reason.increment(batch.size());
    }

    private void finish(Queued queued, WriteState state) {
        pending.remove(queued.decision().id(), queued.entry());
        queued.entry().done().complete(state);
    }

    private void drainUntilStopped() {
        while (!stopped) {
            try {
                Queued first = queue.poll(POLL.toMillis(), TimeUnit.MILLISECONDS);
                if (first != null) {
                    List<Queued> batch = new ArrayList<>(properties.batchSize());
                    batch.add(first);
                    queue.drainTo(batch, properties.batchSize() - 1);
                    write(batch);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        drainRemaining();
    }

    /** Writes what is queued, a batch at a time; past the stop deadline the rest is dropped as stopped. */
    private void drainRemaining() {
        while (drainOnce() > 0) {
            // A batch at a time until the queue is empty.
        }
    }

    /** Ensures this month's and next month's partitions exist, then starts the drain thread. */
    @Override
    public void start() {
        repository.ensurePartitions(LocalDate.now(clock));
        stopped = false;
        drainer = Thread.ofPlatform().name("decision-writer").daemon().start(this::drainUntilStopped);
    }

    /**
     * Stops taking decisions and writes what is queued, spending at most {@code stop-timeout}
     * retrying an unreachable database; what is left then is dropped as stopped.
     */
    @Override
    public void stop() {
        stopDeadlineNanos = System.nanoTime() + properties.stopTimeout().toNanos();
        stopped = true;
        Thread thread = drainer;
        if (thread == null) {
            drainRemaining();
            return;
        }
        try {
            // The thread finishes its batch and drains the rest; the margin covers one last insert.
            if (!thread.join(properties.stopTimeout().plus(POLL).plus(POLL))) {
                log.warn("Decision writer thread did not stop within {}", properties.stopTimeout());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        drainer = null;
    }

    @Override
    public boolean isRunning() {
        return drainer != null;
    }

    @Override
    public int getPhase() {
        return PHASE;
    }

    /**
     * A submitted decision: {@code accepted} says whether it made the queue, {@code done} how its
     * write ended.
     */
    private record Pending(
            DecisionRecord decision, CompletableFuture<WriteState> done, CompletableFuture<Boolean> accepted) {}

    private record Queued(Pending entry, long submittedNanos) {
        DecisionRecord decision() {
            return entry.decision();
        }
    }
}
