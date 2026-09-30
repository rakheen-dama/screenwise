package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import za.co.screenwise.app.platform.ApiProblem;
import za.co.screenwise.app.security.ClientId;

class DecisionLookupTest {

    private static final ClientId A = new ClientId("client-a");
    private static final ClientId B = new ClientId("client-b");

    private final FakeDecisionRepository repository = new FakeDecisionRepository();
    private final DecisionWriter writer = new DecisionWriter(
            repository,
            Decisions.writerProperties(10, 10),
            new SimpleMeterRegistry(),
            Clock.fixed(Decisions.AT, ZoneOffset.UTC));
    private final DecisionLookup lookup = new DecisionLookup(writer, repository);

    @Test
    void aDecisionTheWriterStillHoldsIsAnsweredFromTheFirstCallWithoutTheDatabase() {
        DecisionRecord decision = Decisions.blocked(A.value());
        writer.submit(decision);

        assertThat(lookup.current(decision.id(), A))
                .contains(DecisionResponse.current(StoredDecision.of(decision), LaterStages.NONE));
        assertThat(repository.findClientIds).isEmpty();
        assertThat(repository.laterStagesClientIds).isEmpty();
    }

    @Test
    void aStoredDecisionIsReadWithItsLaterStagesPassingTheClientIdToEveryQuery() {
        DecisionRecord decision = Decisions.review(A.value());
        writer.submit(decision);
        writer.drainOnce();
        StageVerdict human = new StageVerdict(DecisionVerdict.BLOCK, null, Decisions.AT.plusSeconds(60));
        repository.laterStages.put(decision.id(), new LaterStages(Optional.empty(), Optional.of(human)));

        assertThat(lookup.current(decision.id(), A)).hasValueSatisfying(current -> {
            assertThat(current.verdict()).isEqualTo(DecisionVerdict.BLOCK);
            assertThat(current.outcome()).isEqualTo(new DecisionOutcome(DecisionStage.HUMAN_REVIEW, human.decidedAt()));
        });
        assertThat(repository.findClientIds).containsExactly(A.value());
        assertThat(repository.laterStagesClientIds).containsExactly(A.value());
    }

    @Test
    void anotherClientsDecisionIsNotFoundWhetherPendingOrStored() {
        DecisionRecord pending = Decisions.blocked(A.value());
        DecisionRecord stored = Decisions.blocked(A.value());
        writer.submit(stored);
        writer.drainOnce();
        writer.submit(pending);

        assertThat(lookup.current(pending.id(), B)).isEmpty();
        assertThat(lookup.current(stored.id(), B)).isEmpty();
        assertThat(repository.findClientIds).containsExactly(B.value());
        assertThat(repository.laterStagesClientIds).isEmpty();
    }

    @Test
    void anUnknownIdIsNotFound() {
        assertThat(lookup.current(UUID.randomUUID(), A)).isEmpty();
    }

    @Test
    void findStoredWaitsForAPendingDecisionToBeWritten() throws Exception {
        DecisionLookup waiting = new DecisionLookup(writer, repository, Duration.ofSeconds(5));
        DecisionRecord decision = Decisions.blocked(A.value());
        writer.submit(decision);

        try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
            var found = threads.submit(() -> waiting.findStored(decision.id(), A));
            await().atMost(Duration.ofSeconds(5)).until(() -> writer.drainOnce() == 0 && !repository.batches.isEmpty());

            assertThat(found.get(5, TimeUnit.SECONDS)).contains(StoredDecision.of(decision));
        }
    }

    @Test
    void findStoredOfADecisionDroppedWhileWaitingIsNotFound() throws Exception {
        DecisionLookup waiting = new DecisionLookup(writer, repository, Duration.ofSeconds(5));
        DecisionRecord decision = Decisions.blocked(A.value());
        writer.submit(decision);
        repository.badRows.add(decision.id());

        try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
            var found = threads.submit(() -> waiting.findStored(decision.id(), A));
            writer.drainOnce();

            assertThat(found.get(5, TimeUnit.SECONDS)).isEmpty();
        }
    }

    @Test
    void findStoredOfADecisionStillPendingAfterTheWaitIs503() {
        DecisionLookup impatient = new DecisionLookup(writer, repository, Duration.ofMillis(10));
        DecisionRecord decision = Decisions.blocked(A.value());
        writer.submit(decision);

        assertThatThrownBy(() -> impatient.findStored(decision.id(), A))
                .isInstanceOfSatisfying(ApiProblem.class, problem -> {
                    assertThat(problem.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(problem.retryAfter()).isPresent();
                });
    }

    @Test
    void findStoredNeverWaitsOnAnotherClientsPendingDecision() {
        DecisionLookup impatient = new DecisionLookup(writer, repository, Duration.ofSeconds(30));
        DecisionRecord decision = Decisions.blocked(A.value());
        writer.submit(decision);

        assertThat(impatient.findStored(decision.id(), B)).isEmpty();
        assertThat(repository.findClientIds).containsExactly(B.value());
    }
}
