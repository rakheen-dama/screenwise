package za.co.screenwise.app.screening;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import za.co.screenwise.app.decision.DecisionResponse;
import za.co.screenwise.app.security.ClientId;

/** {@code POST /v1/screen}: the synchronous first call. */
@RestController
class ScreenController {

    private final ScreeningService screening;

    ScreenController(ScreeningService screening) {
        this.screening = screening;
    }

    @PostMapping(
            path = "/v1/screen",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    DecisionResponse screen(
            @RequestBody ScreenRequestBody body, @RequestAttribute(ClientId.ATTRIBUTE) ClientId client) {
        return screening.screen(client, body);
    }
}
