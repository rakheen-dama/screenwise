package za.co.screenwise.app.screening;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;
import za.co.screenwise.app.platform.Redacted;

/**
 * The body of {@code POST /v1/screen} as the client sent it; {@link ScreeningService} validates it.
 * Every field may be missing here, so that a missing field is a clear 400 rather than a parse error.
 * The text is {@link Redacted}, so this record prints safely.
 *
 * @param text the text to screen
 * @param textType what kind of text it is; {@code GROUP_NAME} today
 * @param policyProfile the profile to decide with; {@value ScreeningService#DEFAULT_PROFILE} when absent
 * @param clientRef the client's own reference for the item
 * @param localeHint a BCP 47 tag; a hint only, which changes no signal in Phase 1 (design 5.2) and
 *     never skips a check
 */
@Schema(description = "Text to screen.")
record ScreenRequestBody(
        @Schema(type = "string", example = "Riverbank Runners Club", requiredMode = Schema.RequiredMode.REQUIRED)
        @Nullable
        Redacted text,

        @Schema(example = "GROUP_NAME", requiredMode = Schema.RequiredMode.REQUIRED) @Nullable
        String textType,

        @Schema(example = "default") @Nullable String policyProfile,
        @Schema(example = "grp-88231") @Nullable String clientRef,
        @Schema(example = "zu-ZA") @Nullable String localeHint) {}
