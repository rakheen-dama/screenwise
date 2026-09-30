package za.co.screenwise.app.platform;

/** The character rule for text a client sends that the service stores: screened text, references, reasons. */
public final class PrintableText {

    private PrintableText() {}

    /**
     * Refuses control characters, which mean nothing in a name, a reference or a reason, and lone
     * surrogates, which the database refuses: stored text must not fail its write.
     *
     * @throws ApiProblem 400 naming {@code field}, never the value
     */
    public static void require(String value, String field) {
        for (int i = 0; i < value.length(); ) {
            int codePoint = value.codePointAt(i);
            if (Character.getType(codePoint) == Character.CONTROL) {
                throw ApiProblem.badRequest(field + " must not contain control characters.");
            }
            if (Character.getType(codePoint) == Character.SURROGATE) {
                throw ApiProblem.badRequest(field + " must not contain unpaired surrogates.");
            }
            i += Character.charCount(codePoint);
        }
    }

    /** Whitespace, including the no-break spaces {@link String#isBlank()} does not count. */
    public static boolean isSpace(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
    }
}
