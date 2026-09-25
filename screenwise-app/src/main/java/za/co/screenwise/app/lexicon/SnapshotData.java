package za.co.screenwise.app.lexicon;

import java.util.List;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.RestrictedName;

/**
 * The data one engine snapshot is built from, read at one version.
 *
 * @param lexiconVersion the version these rows belong to, from 1
 * @param lexicon ACTIVE lexicon entries
 * @param restrictedNames ACTIVE restricted names
 * @param vocabularies benign vocabulary, one value per source
 */
public record SnapshotData(
        long lexiconVersion,
        List<LexiconEntry> lexicon,
        List<RestrictedName> restrictedNames,
        List<BenignVocabulary> vocabularies) {

    public SnapshotData {
        lexicon = List.copyOf(lexicon);
        restrictedNames = List.copyOf(restrictedNames);
        vocabularies = List.copyOf(vocabularies);
    }

    @Override
    public String toString() {
        return "SnapshotData[lexiconVersion=" + lexiconVersion + ", lexicon=" + lexicon.size() + ", restrictedNames="
                + restrictedNames.size() + ", vocabularies=" + vocabularies.size() + "]";
    }
}
