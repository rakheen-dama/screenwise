package za.co.screenwise.app.decision;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Objects;
import java.util.UUID;

/**
 * The answer to an appeal: the queue item a human reviewer will decide. While the decision has an
 * open item (an earlier appeal or a deep-review escalation), an appeal answers with that item. Poll
 * {@code GET /v1/decisions/{id}} for the outcome.
 *
 * @param appealId the review queue item
 * @param decisionId the decision appealed
 * @param status {@code OPEN} until a reviewer decides
 */
@Schema(description = "An appeal queued for a human reviewer.")
record AppealResponse(
        @Schema(example = "0199a7c3-1f2e-7d4a-8b10-3c5e7a9b1d24")
        UUID appealId,

        @Schema(example = "0199a7c2-5b1e-7c3a-9f10-2d4e6a8b0c12")
        UUID decisionId,

        @Schema(example = "OPEN", allowableValues = "OPEN") String status) {

    static final String OPEN = "OPEN";

    AppealResponse {
        Objects.requireNonNull(appealId, "appealId");
        Objects.requireNonNull(decisionId, "decisionId");
        Objects.requireNonNull(status, "status");
    }
}
