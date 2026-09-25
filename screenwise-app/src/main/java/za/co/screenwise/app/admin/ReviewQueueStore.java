package za.co.screenwise.app.admin;

import java.util.List;
import java.util.UUID;

/** The human review queue. Implementations are thread-safe. */
interface ReviewQueueStore {

    /** What {@link #resolve} did. */
    enum Resolution {
        RESOLVED,
        /** No such item, or another reviewer resolved it first. */
        NOT_OPEN,
        /** The decision row is not written yet; nothing changed. */
        DECISION_NOT_STORED
    }

    /** OPEN items of every client, oldest first, at most {@code limit}. */
    List<QueueRow> openAcrossClients(int limit);

    /**
     * In one transaction: claims the item if it is still OPEN, records the reviewer's verdict in
     * {@code human_review}, adds an {@code exemplar} from the decision's normalised text, and audits.
     * The client id is copied from the claimed row.
     */
    Resolution resolve(UUID itemId, ReviewVerdict verdict, String reviewer);
}
