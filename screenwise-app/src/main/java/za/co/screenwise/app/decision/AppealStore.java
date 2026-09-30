package za.co.screenwise.app.decision;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Puts appeals on the human review queue. Implementations are thread-safe. */
interface AppealStore {

    /**
     * Queues an OPEN {@code review_queue_item} with reason {@code APPEAL} for the client's decision,
     * unless the decision already has an open item, an earlier appeal or a deep-review escalation:
     * then nothing is stored, and the open item answers. The decision must be stored (ADR 0011:
     * nothing points at a decision that was never written).
     *
     * @param reason the user's reason, or null; screened text
     * @return the id of the decision's open queue item
     */
    UUID open(UUID decisionId, String clientId, @Nullable String reason);
}
