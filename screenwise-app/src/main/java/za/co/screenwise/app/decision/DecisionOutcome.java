package za.co.screenwise.app.decision;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Objects;

/**
 * Where a decision's current verdict came from, as {@code GET /v1/decisions/{id}} reports it.
 *
 * @param stage the stage that produced the current verdict
 * @param decidedAt when that stage decided
 */
@Schema(description = "The stage that produced the current verdict.")
public record DecisionOutcome(
        @Schema(example = "HUMAN_REVIEW") DecisionStage stage, Instant decidedAt) {

    public DecisionOutcome {
        Objects.requireNonNull(stage, "stage");
        Objects.requireNonNull(decidedAt, "decidedAt");
    }
}
