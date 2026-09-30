package za.co.screenwise.app.decision;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import za.co.screenwise.app.platform.ApiProblem;
import za.co.screenwise.app.security.ClientId;

/**
 * Finds a client's decision: first among those the writer still holds, then in the table. A
 * decision that belongs to another client is not found, exactly like one that does not exist.
 */
@Service
public class DecisionLookup {

    /** How long {@link #findStored} waits for a pending decision's row. */
    static final Duration WRITE_WAIT = Duration.ofSeconds(5);

    private static final Duration RETRY_AFTER = Duration.ofSeconds(10);

    private final DecisionWriter writer;
    private final DecisionRepository repository;
    private final Duration writeWait;

    @Autowired
    DecisionLookup(DecisionWriter writer, DecisionRepository repository) {
        this(writer, repository, WRITE_WAIT);
    }

    DecisionLookup(DecisionWriter writer, DecisionRepository repository, Duration writeWait) {
        this.writer = writer;
        this.repository = repository;
        this.writeWait = writeWait;
    }

    /**
     * The current state of the decision with this id if it belongs to {@code client}, pending or
     * stored: its verdict after any deep or human review (docs/design/03-api.md).
     */
    Optional<DecisionResponse> current(UUID id, ClientId client) {
        Optional<DecisionRecord> pending = writer.pending(id);
        if (pending.isPresent()) {
            // Deep review and appeals wait for the row (findStored), so a pending decision has no
            // later stage, and it is answered without the database.
            return pending.filter(record -> record.clientId().equals(client.value()))
                    .map(record -> DecisionResponse.current(StoredDecision.of(record), LaterStages.NONE));
        }
        return repository
                .find(id, client.value())
                .map(decision -> DecisionResponse.current(decision, repository.laterStages(id, client.value())));
    }

    /**
     * The decision with this id if it belongs to {@code client} and its row exists, waiting for a
     * pending one to be written. For callers that store rows pointing at the decision, such as deep
     * review: nothing may point at a decision that was never stored (ADR 0011).
     *
     * @throws ApiProblem 503 if a pending decision is not written within the wait
     */
    public Optional<StoredDecision> findStored(UUID id, ClientId client) {
        Optional<DecisionRecord> pending = writer.pending(id);
        if (pending.isPresent() && pending.get().clientId().equals(client.value())) {
            switch (writer.awaitWritten(id, writeWait)) {
                case DROPPED -> {
                    return Optional.empty();
                }
                case STILL_PENDING ->
                    throw ApiProblem.serviceUnavailable(
                            "The decision is not stored yet; try again later.", RETRY_AFTER);
                case WRITTEN, NOT_PENDING -> {
                    // Stored now: read it back below.
                }
            }
        }
        return repository.find(id, client.value());
    }
}
