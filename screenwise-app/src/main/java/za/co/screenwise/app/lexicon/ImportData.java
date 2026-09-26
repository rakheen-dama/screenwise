package za.co.screenwise.app.lexicon;

import java.util.List;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.RestrictedName;

/**
 * Validated rows read from a data root, ready to store.
 *
 * @param unreviewed the ids (and vocabulary file paths) of rows marked {@code unreviewed}
 * @param files how many files the root holds
 * @param digest SHA-256 over those files, in hex
 */
record ImportData(
        List<LexiconEntry> lexicon,
        List<RestrictedName> restrictedNames,
        List<BenignVocabulary> vocabularies,
        List<String> unreviewed,
        int files,
        String digest) {

    ImportData {
        lexicon = List.copyOf(lexicon);
        restrictedNames = List.copyOf(restrictedNames);
        vocabularies = List.copyOf(vocabularies);
        unreviewed = List.copyOf(unreviewed);
    }
}
