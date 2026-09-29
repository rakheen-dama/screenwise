package za.co.screenwise.app.decision;

import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RestController;
import za.co.screenwise.app.platform.ApiProblem;
import za.co.screenwise.app.security.ClientId;

/** {@code GET /v1/decisions/{id}}: a decision and its current state, for polling. */
@RestController
class DecisionController {

    private final DecisionLookup lookup;

    DecisionController(DecisionLookup lookup) {
        this.lookup = lookup;
    }

    // SKELETON: completed by T-035 (current state after deep and human review)
    @GetMapping(path = "/v1/decisions/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    DecisionResponse get(@PathVariable UUID id, @RequestAttribute(ClientId.ATTRIBUTE) ClientId client) {
        return lookup.find(id, client)
                .map(DecisionResponse::of)
                .orElseThrow(() -> ApiProblem.notFound("No decision with that id."));
    }
}
