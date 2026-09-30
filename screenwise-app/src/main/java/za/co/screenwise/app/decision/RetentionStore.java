package za.co.screenwise.app.decision;

import java.time.Instant;
import java.util.function.UnaryOperator;

/** Where {@link RetentionJob} finds and rewrites expired decision text. Implementations are thread-safe. */
interface RetentionStore {

    /**
     * In one transaction, takes up to {@code limit} decisions of any client created before
     * {@code cutoff} whose original text is not yet hashed, replaces each text with
     * {@code hash.apply(text)}, clears its client reference and marks it hashed. Rows another
     * instance is working on are skipped.
     * Nothing else in the row changes; {@code normalised_text} is kept (inbox, 2026-09-25).
     *
     * @return how many decisions were hashed; fewer than {@code limit} means none are left
     */
    int hashOriginalText(Instant cutoff, int limit, UnaryOperator<String> hash);

    /**
     * Clears the reason of every appeal of any client queued before {@code cutoff}: it is what a
     * user wrote, so it is held no longer than decision text. The queue item and its verdict stay.
     *
     * @return how many reasons were cleared
     */
    int clearAppealReasons(Instant cutoff);
}
