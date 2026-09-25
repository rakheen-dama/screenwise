package za.co.screenwise.app.lexicon;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * A validated lexicon term from the console, ready to store. Prints without its term.
 *
 * @param term lower case, stripped, 1 to 100 code points
 * @param languages at least one tag of the id's language shape; the first names the id
 * @param category what kind of harm
 * @param targetGroup present for {@link Category#HATE_SPEECH}
 * @param severity LOW to SEVERE
 */
record NewTerm(
        String term, List<String> languages, Category category, Optional<TargetGroup> targetGroup, Severity severity) {

    NewTerm {
        Objects.requireNonNull(term, "term");
        languages = List.copyOf(languages);
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(targetGroup, "targetGroup");
        Objects.requireNonNull(severity, "severity");
    }

    @Override
    public String toString() {
        return "NewTerm[languages=" + languages + ", category=" + category + ", severity=" + severity + "]";
    }
}
