package za.co.screenwise.app.lexicon;

/** The data root given to the import is not a directory. */
final class ImportRootException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    ImportRootException() {
        super("the data root is not a directory");
    }
}
