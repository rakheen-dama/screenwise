package za.co.screenwise.app.decision;

import java.time.LocalDate;
import java.util.List;

/** Stores decisions. Implementations are thread-safe. */
interface DecisionRepository {

    /** Creates the {@code decision} partitions for the month of {@code day} and the next, if missing. */
    void ensurePartitions(LocalDate day);

    /** Inserts every record and its signals in one transaction; throws if any fails. */
    void insert(List<DecisionRecord> batch);
}
