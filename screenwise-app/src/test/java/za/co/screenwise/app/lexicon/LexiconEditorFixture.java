package za.co.screenwise.app.lexicon;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A {@link LexiconEditor} over an in-memory store, for other features' tests. */
public final class LexiconEditorFixture {

    private final List<NewTerm> added = new ArrayList<>();
    private final List<String> editors = new ArrayList<>();
    private final List<String> activations = new ArrayList<>();
    private final List<String> rejections = new ArrayList<>();
    private final List<LexiconEditor.Entry> entries = new ArrayList<>();
    private @Nullable String refusal;
    private final LexiconEditor editor = new LexiconEditor(new LexiconEditStore() {
        @Override
        public LexiconEditor.Added add(NewTerm term, String by) {
            added.add(term);
            editors.add(by);
            return new LexiconEditor.Added("LEX-en-0007");
        }

        @Override
        public LexiconEditor.Activated activate(String id, String approver) {
            if (refusal != null) {
                throw new LexiconEditor.Refused(refusal);
            }
            activations.add(id + " by " + approver);
            return new LexiconEditor.Activated(id, 12);
        }

        @Override
        public void reject(String id, String approver) {
            if (refusal != null) {
                throw new LexiconEditor.Refused(refusal);
            }
            rejections.add(id + " by " + approver);
        }

        @Override
        public List<LexiconEditor.Entry> list() {
            return List.copyOf(entries);
        }

        @Override
        public List<LexiconEditor.Entry> drafts() {
            return entries.stream()
                    .filter(entry -> "DRAFT".equals(entry.status()))
                    .toList();
        }
    });

    public LexiconEditor editor() {
        return editor;
    }

    public void addEntry(LexiconEditor.Entry entry) {
        entries.add(entry);
    }

    /** Every activation and rejection from now on is refused with this message. */
    public void refuse(String message) {
        this.refusal = message;
    }

    /** Number of terms stored so far. */
    public int addedCount() {
        return added.size();
    }

    public List<String> editors() {
        return List.copyOf(editors);
    }

    /** {@code "<id> by <approver>"} per activation. */
    public List<String> activations() {
        return List.copyOf(activations);
    }

    /** {@code "<id> by <approver>"} per rejection. */
    public List<String> rejections() {
        return List.copyOf(rejections);
    }
}
