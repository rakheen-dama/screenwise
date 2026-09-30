package za.co.screenwise.app.decision;

import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A later stage's stored verdict on a decision.
 *
 * @param verdict what the stage concluded
 * @param rationale deep review's explanation; null for a human verdict
 * @param decidedAt when the stage decided
 */
record StageVerdict(DecisionVerdict verdict, @Nullable String rationale, Instant decidedAt) {

    StageVerdict {
        Objects.requireNonNull(verdict, "verdict");
        Objects.requireNonNull(decidedAt, "decidedAt");
    }
}
