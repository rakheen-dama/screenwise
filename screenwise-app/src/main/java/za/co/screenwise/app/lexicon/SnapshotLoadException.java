package za.co.screenwise.app.lexicon;

/** A stored row that cannot become part of a snapshot. The message names the table, row id and column, never a value. */
public final class SnapshotLoadException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    SnapshotLoadException(String message) {
        super(message);
    }
}
