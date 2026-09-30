package za.co.screenwise.app.decision;

import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import za.co.screenwise.app.security.ClientId;

/**
 * {@code POST /v1/decisions/{id}/appeal}: 202, because a human decides later. The body is optional;
 * a body that is sent must be JSON.
 */
@RestController
class AppealController {

    private final AppealService appeals;

    AppealController(AppealService appeals) {
        this.appeals = appeals;
    }

    @PostMapping(path = "/v1/decisions/{id}/appeal", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    AppealResponse appeal(
            @PathVariable UUID id,
            @RequestBody(required = false) @Nullable AppealRequestBody body,
            @RequestAttribute(ClientId.ATTRIBUTE) ClientId client) {
        return appeals.appeal(id, client, body);
    }
}
