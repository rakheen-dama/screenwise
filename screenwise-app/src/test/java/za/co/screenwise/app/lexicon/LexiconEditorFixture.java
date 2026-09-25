package za.co.screenwise.app.lexicon;

import java.util.ArrayList;
import java.util.List;

/** A {@link LexiconEditor} over an in-memory store, for other features' tests. */
public final class LexiconEditorFixture {

    private final List<NewTerm> added = new ArrayList<>();
    private final List<String> editors = new ArrayList<>();
    private final List<LexiconEditor.Entry> entries = new ArrayList<>();
    private final LexiconEditor editor = new LexiconEditor(
            new LexiconEditStore() {
                @Override
                public LexiconEditor.Added addAndActivate(NewTerm term, String by) {
                    added.add(term);
                    editors.add(by);
                    return new LexiconEditor.Added("LEX-en-0007", 12);
                }

                @Override
                public List<LexiconEditor.Entry> list() {
                    return List.copyOf(entries);
                }
            },
            new LexiconConsoleProperties(true));

    public LexiconEditor editor() {
        return editor;
    }

    public void addEntry(LexiconEditor.Entry entry) {
        entries.add(entry);
    }

    /** Number of terms stored so far. */
    public int addedCount() {
        return added.size();
    }

    public List<String> editors() {
        return List.copyOf(editors);
    }
}
