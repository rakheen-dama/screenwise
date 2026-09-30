package za.co.screenwise.app.decision;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;

/**
 * Records batches and serves them back by id and client. Can fail the next write, fail writes as an
 * unreachable database would, fail batches holding a bad row, or fail every partition call.
 */
final class FakeDecisionRepository implements DecisionRepository {

    final List<List<DecisionRecord>> batches = Collections.synchronizedList(new ArrayList<>());
    final List<LocalDate> partitionDays = new ArrayList<>();
    final List<String> findClientIds = Collections.synchronizedList(new ArrayList<>());
    final Set<UUID> hashedTexts = ConcurrentHashMap.newKeySet();
    /** Deep and human reviews by decision, as their tables would hold them for the decision's client. */
    final Map<UUID, LaterStages> laterStages = new ConcurrentHashMap<>();

    final List<String> laterStagesClientIds = Collections.synchronizedList(new ArrayList<>());
    volatile boolean failNext;
    volatile boolean failPartitions;
    /** Inserts fail as if the database were unreachable, this many times. */
    final AtomicInteger unreachableFor = new AtomicInteger();
    /** A batch holding one of these ids fails as a bad row would, however often it is retried. */
    final Set<UUID> badRows = ConcurrentHashMap.newKeySet();

    final AtomicInteger insertCalls = new AtomicInteger();
    /** How long every insert takes before it succeeds or fails, as a database that answers slowly would. */
    volatile Duration insertDelay = Duration.ZERO;

    @Override
    public void ensurePartitions(LocalDate day) {
        if (failPartitions) {
            throw new IllegalStateException("database unavailable");
        }
        partitionDays.add(day);
    }

    @Override
    public void insert(List<DecisionRecord> batch) {
        insertCalls.incrementAndGet();
        if (!insertDelay.isZero()) {
            try {
                Thread.sleep(insertDelay);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (unreachableFor.getAndUpdate(n -> Math.max(0, n - 1)) > 0) {
            throw new CannotGetJdbcConnectionException("database unreachable");
        }
        if (failNext) {
            failNext = false;
            throw new IllegalStateException("bad batch");
        }
        if (batch.stream().anyMatch(decision -> badRows.contains(decision.id()))) {
            throw new DataIntegrityViolationException("bad row");
        }
        batches.add(List.copyOf(batch));
    }

    @Override
    public Optional<StoredDecision> find(UUID id, String clientId) {
        findClientIds.add(clientId);
        return written().stream()
                .filter(record -> record.id().equals(id) && record.clientId().equals(clientId))
                .findFirst()
                .map(record -> {
                    StoredDecision stored = StoredDecision.of(record);
                    return hashedTexts.contains(record.id()) ? stored.withTextHashed() : stored;
                });
    }

    @Override
    public LaterStages laterStages(UUID id, String clientId) {
        laterStagesClientIds.add(clientId);
        boolean owned = written().stream()
                .anyMatch(record -> record.id().equals(id) && record.clientId().equals(clientId));
        return owned ? laterStages.getOrDefault(id, LaterStages.NONE) : LaterStages.NONE;
    }

    List<DecisionRecord> written() {
        synchronized (batches) {
            return batches.stream().flatMap(List::stream).toList();
        }
    }
}
