package za.co.screenwise.app.archfixture.requestpath;

/** A request-path entry point that stays in memory. */
public final class CleanController {

    public int screen(String text) {
        return text.length();
    }
}
