package za.co.screenwise.app.lexicon;

import java.util.List;

/**
 * Console writes and reads of the lexicon. Implementations are thread-safe and receive ids and
 * usernames only; the terms they audit are read back from the rows themselves.
 */
interface LexiconEditStore {

    /**
     * Allocates the next {@code LEX-<lang>-<n>} id, inserts the term as DRAFT with the editor as
     * its creator and audits {@code lexicon.create}. No lexicon version: nothing is live yet.
     */
    LexiconEditor.Added add(NewTerm term, String editor);

    /**
     * In one transaction under the version lock: makes a DRAFT entry ACTIVE, records a lexicon
     * version created by the entry's creator and approved by {@code approver}, and audits {@code
     * lexicon.activate}. The insert into {@code lexicon_version} makes every instance reload.
     *
     * @throws LexiconEditor.Refused with {@link LexiconEditor#OWN_DRAFT} if the approver drafted
     *     the entry, or {@link LexiconEditor#NOT_A_DRAFT} if there is no DRAFT entry with that id;
     *     nothing is written
     */
    LexiconEditor.Activated activate(String id, String approver);

    /**
     * Makes a DRAFT entry RETIRED, so it is never loaded and its id is never reused, and audits
     * {@code lexicon.reject}. No lexicon version: the engine never saw the entry.
     *
     * @throws LexiconEditor.Refused with {@link LexiconEditor#NOT_A_DRAFT} if there is no DRAFT
     *     entry with that id; nothing is written
     */
    void reject(String id, String approver);

    /** Every entry, newest first. */
    List<LexiconEditor.Entry> list();

    /** DRAFT entries only, oldest first, so the approver sees what has waited longest. */
    List<LexiconEditor.Entry> drafts();
}
