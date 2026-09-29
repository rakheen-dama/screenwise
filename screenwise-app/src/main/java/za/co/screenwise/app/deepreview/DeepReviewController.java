package za.co.screenwise.app.deepreview;

import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import za.co.screenwise.app.decision.DecisionResponse;
import za.co.screenwise.app.platform.ApiProblem;
import za.co.screenwise.app.security.ClientId;

/** {@code POST /v1/decisions/{id}/deep-review}: the optional second call. */
@RestController
class DeepReviewController {

    private final DeepReviewService deepReview;

    DeepReviewController(DeepReviewService deepReview) {
        this.deepReview = deepReview;
    }

    @PostMapping(path = "/v1/decisions/{id}/deep-review", produces = MediaType.APPLICATION_JSON_VALUE)
    DecisionResponse review(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "sync") String mode,
            @RequestAttribute(ClientId.ATTRIBUTE) ClientId client) {
        if (!mode.equals("sync")) {
            throw ApiProblem.badRequest("mode must be sync; async deep review is not available yet.");
        }
        return deepReview.review(id, client);
    }
}
