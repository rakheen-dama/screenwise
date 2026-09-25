package za.co.screenwise.app.admin;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One OPEN queue item as the console lists it. Prints without the text.
 *
 * @param itemId the queue item, which the Allow and Block actions name
 * @param decisionId the decision under review
 * @param clientId the client it came from
 * @param reason why it is queued, for example {@code DEEP_REVIEW_ESCALATED}
 * @param createdAt when it was queued
 * @param text the screened text; null while the async writer has not stored the decision yet
 * @param severe true if any signal was SEVERE: the text is blurred until clicked
 */
record QueueRow(
        UUID itemId,
        UUID decisionId,
        String clientId,
        String reason,
        Instant createdAt,
        @Nullable String text,
        boolean severe) {

    @Override
    public String toString() {
        return "QueueRow[itemId=" + itemId + ", decisionId=" + decisionId + ", clientId=" + clientId + "]";
    }
}
