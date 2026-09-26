package za.co.screenwise.app.lexicon;

import java.util.List;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.RestrictedName;

/** Validated rows read from a data root, ready to store. */
record ImportData(
        List<LexiconEntry> lexicon, List<RestrictedName> restrictedNames, List<BenignVocabulary> vocabularies) {

    ImportData {
        lexicon = List.copyOf(lexicon);
        restrictedNames = List.copyOf(restrictedNames);
        vocabularies = List.copyOf(vocabularies);
    }

    int tokenCount() {
        return vocabularies.stream()
                .mapToInt(vocabulary -> vocabulary.tokens().size())
                .sum();
    }
}
