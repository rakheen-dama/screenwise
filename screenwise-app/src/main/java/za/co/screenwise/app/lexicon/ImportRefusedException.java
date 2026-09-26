package za.co.screenwise.app.lexicon;

import java.util.List;

/**
 * The import was refused before anything was written: rows marked unreviewed, or lexicon ids that
 * belong to rows the importer did not create (the console's, for example). Names the ids (and
 * vocabulary file paths), never their text.
 */
final class ImportRefusedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final List<String> ids;

    ImportRefusedException(String reason, List<String> ids) {
        super(reason + ": " + String.join(", ", ids) + "; nothing was written");
        this.ids = List.copyOf(ids);
    }

    List<String> ids() {
        return ids;
    }
}
