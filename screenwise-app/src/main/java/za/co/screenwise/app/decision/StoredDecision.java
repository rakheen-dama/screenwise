package za.co.screenwise.app.decision;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import za.co.screenwise.app.platform.Redacted;
import za.co.screenwise.core.engine.ReasonCode;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.engine.Versions;

/**
 * A first-call decision as it is read back, whether still waiting in the writer or already stored.
 * Carries the screened text and the signals for the deep-review provider; {@link DecisionResponse}
 * is what a client may see of it.
 *
 * @param id the decision id
 * @param clientId the tenant it belongs to
 * @param text what was screened
 * @param verdict the first call's verdict
 * @param confidence the first call's confidence
 * @param reasonCodes the first call's reason codes
 * @param versions the versions that produced it
 * @param signals the evidence behind it; never sent to a client
 * @param createdAt when the first call made it
 * @param textHashed true once retention replaced the text with its salted hash: {@code text} is
 *     then the hash, not what was screened, and must not be treated as the text
 */
public record StoredDecision(
        UUID id,
        String clientId,
        Redacted text,
        Verdict verdict,
        double confidence,
        List<ReasonCode> reasonCodes,
        Versions versions,
        List<Signal> signals,
        Instant createdAt,
        boolean textHashed) {

    public StoredDecision {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(clientId, "clientId");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(verdict, "verdict");
        reasonCodes = List.copyOf(reasonCodes);
        Objects.requireNonNull(versions, "versions");
        signals = List.copyOf(signals);
        Objects.requireNonNull(createdAt, "createdAt");
    }

    /** The stored form of {@code record}, as it reads back before and after the write. */
    public static StoredDecision of(DecisionRecord record) {
        var result = record.result();
        return new StoredDecision(
                record.id(),
                record.clientId(),
                Redacted.of(record.request().text()),
                result.verdict(),
                result.confidence(),
                result.reasonCodes(),
                result.versions(),
                result.signals(),
                record.createdAt(),
                false);
    }

    /** This decision as it reads once retention has hashed its text. */
    public StoredDecision withTextHashed() {
        return new StoredDecision(
                id, clientId, text, verdict, confidence, reasonCodes, versions, signals, createdAt, true);
    }
}
