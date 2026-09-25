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
        return new DecisionWriter(repository, new DecisionWriterProperties(capacity, batchSize), meters, CLOCK);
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
    void aFailedBatchIsDroppedCountedAndTheWriterCarriesOn() {
        writer.submit(Decisions.blocked("client-a"));
        writer.submit(Decisions.blocked("client-a"));
        writer.submit(Decisions.blocked("client-a"));
        repository.failNext = true;

        assertThat(writer.drainOnce()).isEqualTo(2);
        assertThat(writer.drainOnce()).isEqualTo(1);

        assertThat(dropped("write_failed")).isEqualTo(2);
        assertThat(meters.counter("screenwise.decisions.written").count()).isEqualTo(1);
        assertThat(repository.batches).extracting(List::size).containsExactly(1);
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
        repository.failNext = true;

        writer.drainOnce();

        assertThat(writer.pending(rejected.id())).as("queue full").isEmpty();
        assertThat(writer.pending(queued.get(0).id())).as("write failed").isEmpty();
        assertThat(writer.pending(queued.get(1).id())).as("write failed").isEmpty();
        assertThat(writer.pending(queued.get(2).id())).as("still queued").isPresent();
    }

    private double dropped(String reason) {
        return meters.counter("screenwise.decisions.dropped", "reason", reason).count();
    }

    private double depth() {
        return meters.get("screenwise.decisions.queue.depth").gauge().value();
    }
}
