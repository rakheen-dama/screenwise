package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import za.co.screenwise.app.security.ClientId;

class DecisionLookupTest {

    private static final ClientId A = new ClientId("client-a");
    private static final ClientId B = new ClientId("client-b");

    private final FakeDecisionRepository repository = new FakeDecisionRepository();
    private final DecisionWriter writer = new DecisionWriter(
            repository,
            new DecisionWriterProperties(10, 10),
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
}
