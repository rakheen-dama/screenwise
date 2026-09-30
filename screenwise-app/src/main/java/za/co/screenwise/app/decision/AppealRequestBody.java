package za.co.screenwise.app.decision;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;
import za.co.screenwise.app.platform.Redacted;

/**
 * The optional body of {@code POST /v1/decisions/{id}/appeal}; {@link AppealService} validates it.
 * The reason is what a user wrote, so it is treated as screened text: {@link Redacted}, never logged.
 *
 * @param reason why the user disputes the decision, as the client passes it on
 */
@Schema(description = "An appeal against a decision. The body and the reason are optional.")
record AppealRequestBody(
        @Schema(
                type = "string",
                example = "Our club is named after the river.",
                maxLength = AppealService.REASON_MAX_CODE_POINTS)
        @Nullable
        Redacted reason) {}
