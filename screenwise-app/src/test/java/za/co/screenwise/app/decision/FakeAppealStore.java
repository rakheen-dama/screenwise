package za.co.screenwise.app.decision;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;

/** Open appeals in memory, one per client and decision, as the unique index keeps them. */
final class FakeAppealStore implements AppealStore {

    /** One stored queue row. */
    record Row(
            UUID id,
            UUID decisionId,
            String clientId,
            @Nullable String reason) {}

    private record Key(String clientId, UUID decisionId) {}

    private final Map<Key, Row> open = new ConcurrentHashMap<>();
    final List<Row> rows = Collections.synchronizedList(new ArrayList<>());

    @Override
    public UUID open(UUID decisionId, String clientId, @Nullable String reason) {
        return open.computeIfAbsent(new Key(clientId, decisionId), key -> {
                    Row row = new Row(UUID.randomUUID(), decisionId, clientId, reason);
                    rows.add(row);
                    return row;
                })
                .id();
    }

    /** A reviewer resolves the client's open appeal of the decision. */
    void resolve(UUID decisionId, String clientId) {
        open.remove(new Key(clientId, decisionId));
    }
}
