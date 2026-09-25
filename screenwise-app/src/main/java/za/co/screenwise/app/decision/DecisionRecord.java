package za.co.screenwise.app.decision;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import za.co.screenwise.core.engine.ScreeningRequest;
import za.co.screenwise.core.engine.ScreeningResult;

/**
 * One screening decision as it is stored. The caller chooses the id and the time: the API returns
 * the id before the row exists, and {@code createdAt} decides the month partition. Never prints the
 * screened text.
 *
 * @param id the decision id returned to the client
 * @param clientId the tenant the decision belongs to, from the caller's credentials
 * @param request what was screened
 * @param result what the engine decided, with the versions it used
 * @param createdAt when the decision was made
 */
public record DecisionRecord(
        UUID id, String clientId, ScreeningRequest request, ScreeningResult result, Instant createdAt) {

    public DecisionRecord {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(clientId, "clientId");
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(result, "result");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    @Override
    public String toString() {
        return "DecisionRecord[id=" + id + ", clientId=" + clientId + ", verdict=" + result.verdict() + "]";
    }
}
