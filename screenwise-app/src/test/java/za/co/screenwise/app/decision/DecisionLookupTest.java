package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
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
    void findsADecisionTheWriterStillHolds() {
        DecisionRecord decision = Decisions.blocked(A.value());
        writer.submit(decision);

        assertThat(lookup.find(decision.id(), A)).contains(StoredDecision.of(decision));
        assertThat(repository.findClientIds).isEmpty();
    }

    @Test
    void findsAStoredDecisionPassingTheClientIdToTheRepository() {
        DecisionRecord decision = Decisions.blocked(A.value());
        writer.submit(decision);
        writer.drainOnce();

        assertThat(lookup.find(decision.id(), A)).contains(StoredDecision.of(decision));
        assertThat(repository.findClientIds).containsExactly(A.value());
    }

    @Test
    void anotherClientsDecisionIsNotFoundWhetherPendingOrStored() {
        DecisionRecord pending = Decisions.blocked(A.value());
        DecisionRecord stored = Decisions.blocked(A.value());
        writer.submit(stored);
        writer.drainOnce();
        writer.submit(pending);

        assertThat(lookup.find(pending.id(), B)).isEmpty();
        assertThat(lookup.find(stored.id(), B)).isEmpty();
        assertThat(repository.findClientIds).containsExactly(B.value());
    }

    @Test
    void anUnknownIdIsNotFound() {
        assertThat(lookup.find(UUID.randomUUID(), A)).isEmpty();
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
