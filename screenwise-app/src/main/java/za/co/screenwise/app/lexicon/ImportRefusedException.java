package za.co.screenwise.app.lexicon;

import java.util.List;

/**
 * The import would overwrite lexicon rows it did not create (the console's, for example); nothing
 * was written. Names the ids, never their text.
 */
final class ImportRefusedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final List<String> ids;

    ImportRefusedException(List<String> ids) {
        super("these lexicon ids exist but were not created by the importer: " + String.join(", ", ids)
                + "; give the file rows new ids, nothing was written");
        this.ids = List.copyOf(ids);
    }

    List<String> ids() {
        return ids;
    }
}
