package za.co.screenwise.app.decision;

import java.util.Optional;

/**
 * What deep and human review have stored about a decision. Decisions are append-only (design
 * section 11), so the current state is derived from these rows, never written back to the decision.
 *
 * @param deepReview the decision's deep review, if it had one
 * @param humanReview the latest human verdict, if a reviewer has decided
 */
record LaterStages(Optional<StageVerdict> deepReview, Optional<StageVerdict> humanReview) {

    /** No later stage yet. */
    static final LaterStages NONE = new LaterStages(Optional.empty(), Optional.empty());
}
