package za.co.screenwise.app.decision;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Stores decisions. Implementations are thread-safe. */
interface DecisionRepository {

    /** Creates the {@code decision} partitions for the month of {@code day} and the next, if missing. */
    void ensurePartitions(LocalDate day);

    /** Inserts every record and its signals in one transaction; throws if any fails. */
    void insert(List<DecisionRecord> batch);

    /** The stored decision with this id, if it belongs to {@code clientId}. */
    Optional<StoredDecision> find(UUID id, String clientId);

    /** The deep review and the latest human review of decision {@code id}, both of {@code clientId}. */
    LaterStages laterStages(UUID id, String clientId);
}
