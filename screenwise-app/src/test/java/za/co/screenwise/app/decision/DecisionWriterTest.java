package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.micrometer.core.instrument.MockClock;
import io.micrometer.core.instrument.simple.SimpleConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class DecisionWriterTest {

    private static final Clock CLOCK = Clock.fixed(Decisions.AT, ZoneOffset.UTC);

    private final FakeDecisionRepository repository = new FakeDecisionRepository();
    private final MockClock meterClock = new MockClock();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry(SimpleConfig.DEFAULT, meterClock);
    private DecisionWriter writer = writer(3, 2);

    private DecisionWriter writer(int capacity, int batchSize) {
        return new DecisionWriter(repository, Decisions.writerProperties(capacity, batchSize), meters, CLOCK);
    }

    @AfterEach
    void stopWriter() {
        if (writer.isRunning()) {
            writer.stop();
        }
    }

    @Test
    void writesQueuedRecordsInBatchesOfAtMostTheBatchSize() {
        writer = writer(10, 2);
        List<DecisionRecord> submitted = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            DecisionRecord decision = Decisions.blocked("client-a");
            submitted.add(decision);
            assertThat(writer.submit(decision)).isTrue();
        }

        while (writer.drainOnce() > 0) {
            // keep draining
        }

        assertThat(repository.batches).extracting(List::size).containsExactly(2, 2, 1);
        assertThat(repository.batches.stream().flatMap(List::stream)).containsExactlyElementsOf(submitted);
        assertThat(meters.counter("screenwise.decisions.written").count()).isEqualTo(5);
    }

    @Test
    void drainingAnEmptyQueueWritesNothing() {
        assertThat(writer.drainOnce()).isZero();
        assertThat(repository.batches).isEmpty();
    }

    @Test
    void aFullQueueRejectsAndCountsTheNewRecordWithoutBlocking() {
        for (int i = 0; i < 3; i++) {
            assertThat(writer.submit(Decisions.blocked("client-a"))).isTrue();
        }

        boolean accepted = writer.submit(Decisions.blocked("client-a"));

        assertThat(accepted).isFalse();
        assertThat(dropped("queue_full")).isEqualTo(1);
        assertThat(depth()).isEqualTo(3);
    }

    @Test
    void aBatchTheDatabaseCannotTakeIsRetriedWithBackoffUntilItLands() {
        DecisionRecord first = Decisions.blocked("client-a");
        DecisionRecord second = Decisions.blocked("client-a");
        writer.submit(first);
        writer.submit(second);
        repository.unreachableFor.set(3);

        assertThat(writer.drainOnce()).isEqualTo(2);

        assertThat(repository.batches).containsExactly(List.of(first, second));
        assertThat(repository.insertCalls).hasValue(4);
        assertThat(meters.counter("screenwise.decisions.write.retries").count()).isEqualTo(3);
        assertThat(dropped("write_failed")).isZero();
    }

    @Test
    void aBatchWithABadRowIsWrittenOneByOneAndOnlyTheBadRowIsDropped() {
        writer = writer(10, 5);
        DecisionRecord good = Decisions.blocked("client-a");
        DecisionRecord bad = Decisions.blocked("client-a");
        DecisionRecord alsoGood = Decisions.blocked("client-a");
        writer.submit(good);
        writer.submit(bad);
        writer.submit(alsoGood);
        repository.badRows.add(bad.id());

        assertThat(writer.drainOnce()).isEqualTo(3);

        assertThat(repository.written()).containsExactly(good, alsoGood);
        assertThat(dropped("write_failed")).isEqualTo(1);
        assertThat(meters.counter("screenwise.decisions.written").count()).isEqualTo(2);
        assertThat(writer.awaitWritten(bad.id(), Duration.ZERO)).isEqualTo(DecisionWriter.WriteState.NOT_PENDING);
    }

    @Test
    void awaitWrittenReportsTheOutcomeOfAPendingDecision() throws Exception {
        writer = writer(10, 1);
        DecisionRecord landed = Decisions.blocked("client-a");
        DecisionRecord rejected = Decisions.blocked("client-a");
        writer.submit(landed);
        writer.submit(rejected);
        repository.badRows.add(rejected.id());

        assertThat(writer.awaitWritten(landed.id(), Duration.ZERO)).isEqualTo(DecisionWriter.WriteState.STILL_PENDING);
        var waiting = new CompletableFuture<DecisionWriter.WriteState>();
        Thread waiter = Thread.ofPlatform()
                .start(() -> waiting.complete(writer.awaitWritten(rejected.id(), Duration.ofSeconds(5))));
        // Drain only once the waiter holds the entry and is parked on it: a waiter that looked the
        // id up after the drain would see NOT_PENDING, and the test would race (seen once in CI).
        await().atMost(Duration.ofSeconds(5)).until(() -> waiter.getState() == Thread.State.TIMED_WAITING);
        writer.drainOnce();
        writer.drainOnce();

        assertThat(waiting.get(5, TimeUnit.SECONDS)).isEqualTo(DecisionWriter.WriteState.DROPPED);
        assertThat(writer.awaitWritten(landed.id(), Duration.ZERO)).isEqualTo(DecisionWriter.WriteState.NOT_PENDING);
    }

    @Test
    void awaitWrittenSeesTheCommitOfTheBackgroundWriter() {
        writer = writer(10, 2);
        DecisionRecord decision = Decisions.blocked("client-a");
        writer.submit(decision);
        writer.start();

        var state = writer.awaitWritten(decision.id(), Duration.ofSeconds(5));

        assertThat(state).isIn(DecisionWriter.WriteState.WRITTEN, DecisionWriter.WriteState.NOT_PENDING);
        assertThat(repository.written()).containsExactly(decision);
    }

    @Test
    void aReplayOfAPendingIdIsAcceptedButNotQueuedTwice() {
        DecisionRecord decision = Decisions.blocked("client-a");

        assertThat(writer.submit(decision)).isTrue();
        assertThat(writer.submit(decision)).isTrue();

        assertThat(depth()).isEqualTo(1);
    }

    @Test
    void depthGaugeFollowsTheQueue() {
        writer.submit(Decisions.blocked("client-a"));
        writer.submit(Decisions.blocked("client-a"));
        assertThat(depth()).isEqualTo(2);

        writer.drainOnce();

        assertThat(depth()).isZero();
    }

    @Test
    void lagIsMeasuredFromSubmitToWrite() {
        writer.submit(Decisions.blocked("client-a"));
        meterClock.add(Duration.ofMillis(40));

        writer.drainOnce();

        var lag = meters.timer("screenwise.decisions.write.lag");
        assertThat(lag.count()).isEqualTo(1);
        assertThat(lag.totalTime(TimeUnit.MILLISECONDS)).isEqualTo(40.0);
    }

    @Test
    void startEnsuresPartitionsForTodayAndDrainsInTheBackground() {
        writer = writer(10, 2);
        writer.start();

        assertThat(repository.partitionDays).containsExactly(LocalDate.of(2026, 9, 25));
        DecisionRecord decision = Decisions.blocked("client-a");
        writer.submit(decision);

        await().atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> assertThat(repository.written()).containsExactly(decision));
    }

    @Test
    void stopWritesWhatIsStillQueuedAndLaterSubmitsAreRejected() {
        writer = writer(10, 2);
        // Not started, so nothing drains before stop: all five are still queued when it runs.
        for (int i = 0; i < 5; i++) {
            writer.submit(Decisions.blocked("client-a"));
        }

        writer.stop();

        assertThat(repository.written()).hasSize(5);
        assertThat(writer.submit(Decisions.blocked("client-a"))).isFalse();
        assertThat(dropped("stopped")).isEqualTo(1);
    }

    @Test
    void submitQueuesBeforeStart() {
        // Requests arrive only once the context is up, and the writer starts before the web server;
        // queueing early costs nothing and loses nothing.
        assertThat(writer.submit(Decisions.blocked("client-a"))).isTrue();
        assertThat(depth()).isEqualTo(1);
    }

    @Test
    void aSubmittedDecisionIsPendingUntilItsBatchCommits() {
        DecisionRecord decision = Decisions.blocked("client-a");
        writer.submit(decision);

        assertThat(writer.pending(decision.id())).contains(decision);

        writer.drainOnce();

        assertThat(writer.pending(decision.id())).isEmpty();
        assertThat(repository.written()).containsExactly(decision);
    }

    @Test
    void droppedDecisionsAreNotPending() {
        List<DecisionRecord> queued = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            DecisionRecord decision = Decisions.blocked("client-a");
            queued.add(decision);
            writer.submit(decision);
        }
        DecisionRecord rejected = Decisions.blocked("client-a");
        writer.submit(rejected);
        repository.badRows.add(queued.get(0).id());

        writer.drainOnce();

        assertThat(writer.pending(rejected.id())).as("queue full").isEmpty();
        assertThat(writer.pending(queued.get(0).id())).as("write failed").isEmpty();
        assertThat(writer.pending(queued.get(1).id())).as("written").isEmpty();
        assertThat(writer.pending(queued.get(2).id())).as("still queued").isPresent();
    }

    @Test
    void stoppingWhileTheDatabaseIsUnreachableGivesUpAtTheDeadlineAndCountsWhatIsLeft() {
        writer = new DecisionWriter(
                repository,
                new DecisionWriterProperties(
                        10, 2, Duration.ofMillis(5), Duration.ofMillis(20), Duration.ofMillis(200)),
                meters,
                CLOCK);
        writer.start();
        repository.unreachableFor.set(Integer.MAX_VALUE);
        for (int i = 0; i < 5; i++) {
            writer.submit(Decisions.blocked("client-a"));
        }
        long started = System.nanoTime();

        writer.stop();

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(2));
        assertThat(writer.isRunning()).isFalse();
        assertThat(dropped("stopped")).isEqualTo(5);
        assertThat(repository.written()).isEmpty();
        assertThat(depth()).isZero();
    }

    @Test
    void pastTheStopDeadlineNoFurtherInsertIsAttempted() {
        // Each attempt against a database that is away takes a while (connection or socket timeout);
        // without the check before every insert, 5 batches would each pay for one more attempt.
        writer = new DecisionWriter(
                repository,
                new DecisionWriterProperties(
                        10, 1, Duration.ofMillis(5), Duration.ofMillis(20), Duration.ofMillis(200)),
                meters,
                CLOCK);
        repository.unreachableFor.set(Integer.MAX_VALUE);
        repository.insertDelay = Duration.ofMillis(150);
        for (int i = 0; i < 5; i++) {
            writer.submit(Decisions.blocked("client-a"));
        }
        long started = System.nanoTime();

        writer.stop();

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(600));
        assertThat(dropped("stopped")).isEqualTo(5);
    }

    @Test
    void aReplayAfterADecisionWasRefusedAtCapacityIsRefusedToo() {
        for (int i = 0; i < 3; i++) {
            writer.submit(Decisions.blocked("client-a"));
        }
        DecisionRecord refused = Decisions.blocked("client-a");

        assertThat(writer.submit(refused)).isFalse();
        assertThat(writer.submit(refused)).isFalse();
        assertThat(writer.pending(refused.id())).isEmpty();
    }

    private double dropped(String reason) {
        return meters.counter("screenwise.decisions.dropped", "reason", reason).count();
    }

    private double depth() {
        return meters.get("screenwise.decisions.queue.depth").gauge().value();
    }
}
