package za.co.screenwise.app.decision;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import za.co.screenwise.core.engine.ScreeningRequest;
import za.co.screenwise.core.engine.ScreeningResult;

/**
 * An unstarted {@link DecisionWriter} over an in-memory repository, and a {@link DecisionLookup}
 * over both, for other features' tests. Nothing drains unless {@link #flush()} is called.
 */
public final class DecisionFixture {

    private final FakeDecisionRepository repository = new FakeDecisionRepository();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final DecisionWriter writer = new DecisionWriter(
            repository, new DecisionWriterProperties(100, 100), meters, Clock.fixed(Decisions.AT, ZoneOffset.UTC));
    private final DecisionLookup lookup = new DecisionLookup(writer, repository);

    public DecisionWriter writer() {
        return writer;
    }

    public DecisionLookup lookup() {
        return lookup;
    }

    /** Submits a decision with a random id and returns it. */
    public DecisionRecord submit(String clientId, ScreeningRequest request, ScreeningResult result) {
        DecisionRecord decision = new DecisionRecord(UUID.randomUUID(), clientId, request, result, Decisions.AT);
        writer.submit(decision);
        return decision;
    }

    /** A REVIEW decision for {@code clientId}, submitted. */
    public DecisionRecord submitReview(String clientId) {
        DecisionRecord decision = Decisions.review(clientId);
        writer.submit(decision);
        return decision;
    }

    /** A BLOCK decision for {@code clientId}, submitted. */
    public DecisionRecord submitBlocked(String clientId) {
        DecisionRecord decision = Decisions.blocked(clientId);
        writer.submit(decision);
        return decision;
    }

    public Optional<DecisionRecord> pending(UUID id) {
        return writer.pending(id);
    }

    /** Decisions submitted and not yet written. */
    public int queued() {
        return (int) meters.get("screenwise.decisions.queue.depth").gauge().value();
    }

    /** Writes everything queued to the in-memory repository. */
    public void flush() {
        while (writer.drainOnce() > 0) {
            // until empty
        }
    }

    /** Marks a written decision's text as replaced by its hash, as the retention job does. */
    public void hashText(UUID id) {
        repository.hashedTexts.add(id);
    }

    public List<DecisionRecord> written() {
        return repository.written();
    }
}
