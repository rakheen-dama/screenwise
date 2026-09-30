package za.co.screenwise.app.decision;

import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import za.co.screenwise.app.platform.ApiProblem;
import za.co.screenwise.app.platform.PrintableText;
import za.co.screenwise.app.platform.Redacted;
import za.co.screenwise.app.security.ClientId;

/**
 * {@code POST /v1/decisions/{id}/appeal}: a client passes on a user's appeal or complaint, and the
 * decision joins the human review queue with reason {@code APPEAL} (docs/design/11-feedback-admin.md,
 * 12.1). Any verdict can be appealed; a reviewer's answer becomes the decision's current state.
 *
 * <ul>
 *   <li>Another client's decision is 404, like one that does not exist.
 *   <li>While the decision has an open queue item, an earlier appeal or a deep-review escalation,
 *       an appeal answers with that item and queues nothing, whatever its reason: a reviewer decides
 *       a decision once at a time.
 *   <li>A decision past its retention period is 409: the reviewer could see only its hash.
 *   <li>The optional reason is screened text: at most {@value #REASON_MAX_CODE_POINTS} code points,
 *       no control characters, never logged. A blank reason counts as none.
 * </ul>
 */
@Service
class AppealService {

    static final int REASON_MAX_CODE_POINTS = 500;

    private final DecisionLookup decisions;
    private final AppealStore appeals;

    AppealService(DecisionLookup decisions, AppealStore appeals) {
        this.decisions = decisions;
        this.appeals = appeals;
    }

    /**
     * Queues an appeal of decision {@code id} for {@code client}.
     *
     * @throws ApiProblem 400 for an invalid reason, 404 if the client has no such decision, 409 if its
     *     text is past retention, 503 if the decision is not stored yet
     */
    AppealResponse appeal(UUID id, ClientId client, @Nullable AppealRequestBody body) {
        String reason = reason(body);
        StoredDecision decision =
                decisions.findStored(id, client).orElseThrow(() -> ApiProblem.notFound("No decision with that id."));
        if (decision.textHashed()) {
            throw ApiProblem.conflict("The decision is past its retention period, so its text is no longer held.");
        }
        return new AppealResponse(appeals.open(id, client.value(), reason), id, AppealResponse.OPEN);
    }

    private static @Nullable String reason(@Nullable AppealRequestBody body) {
        Redacted wrapped = body == null ? null : body.reason();
        if (wrapped == null) {
            return null;
        }
        String reason = wrapped.reveal();
        if (reason.codePoints().allMatch(PrintableText::isSpace)) {
            return null;
        }
        if (reason.codePointCount(0, reason.length()) > REASON_MAX_CODE_POINTS) {
            throw ApiProblem.badRequest("reason must be at most " + REASON_MAX_CODE_POINTS + " code points.");
        }
        PrintableText.require(reason, "reason");
        return reason;
    }
}
