package za.co.screenwise.app.decision;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Records batches and serves them back by id and client; can fail the next write or every partition call. */
final class FakeDecisionRepository implements DecisionRepository {

    final List<List<DecisionRecord>> batches = Collections.synchronizedList(new ArrayList<>());
    final List<LocalDate> partitionDays = new ArrayList<>();
    final List<String> findClientIds = Collections.synchronizedList(new ArrayList<>());
    volatile boolean failNext;
    volatile boolean failPartitions;

    @Override
    public void ensurePartitions(LocalDate day) {
        if (failPartitions) {
            throw new IllegalStateException("database unavailable");
        }
        partitionDays.add(day);
    }

    @Override
    public void insert(List<DecisionRecord> batch) {
        if (failNext) {
            failNext = false;
            throw new IllegalStateException("database unavailable");
        }
        batches.add(List.copyOf(batch));
    }

    @Override
    public Optional<StoredDecision> find(UUID id, String clientId) {
        findClientIds.add(clientId);
        return written().stream()
                .filter(record -> record.id().equals(id) && record.clientId().equals(clientId))
                .findFirst()
                .map(StoredDecision::of);
    }

    List<DecisionRecord> written() {
        synchronized (batches) {
            return batches.stream().flatMap(List::stream).toList();
        }
    }
}
