package za.co.screenwise.app.decision;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import za.co.screenwise.app.security.ClientId;

/**
 * Finds a client's decision: first among those the writer still holds, then in the table. A
 * decision that belongs to another client is not found, exactly like one that does not exist.
 */
@Service
public class DecisionLookup {

    private final DecisionWriter writer;
    private final DecisionRepository repository;

    DecisionLookup(DecisionWriter writer, DecisionRepository repository) {
        this.writer = writer;
        this.repository = repository;
    }

    /** The decision with this id if it belongs to {@code client}. */
    public Optional<StoredDecision> find(UUID id, ClientId client) {
        Optional<DecisionRecord> pending = writer.pending(id);
        if (pending.isPresent()) {
            return pending.filter(record -> record.clientId().equals(client.value()))
                    .map(StoredDecision::of);
        }
        return repository.find(id, client.value());
    }
}
