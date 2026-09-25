package za.co.screenwise.app.lexicon;

import java.util.List;

/** Console writes and reads of the lexicon. Implementations are thread-safe. */
interface LexiconEditStore {

    /**
     * In one transaction under the version lock: allocates the next {@code LEX-<lang>-<n>} id,
     * inserts the term as DRAFT, activates it, records a new lexicon version and audits both steps.
     */
    LexiconEditor.Added addAndActivate(NewTerm term, String editor);

    /** Every entry, newest first. */
    List<LexiconEditor.Entry> list();
}
