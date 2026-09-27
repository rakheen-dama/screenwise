package za.co.screenwise.app.lexicon;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.RestrictedName;
import za.co.screenwise.core.policy.PolicyProfile;

/**
 * The data one engine snapshot is built from, read at one version.
 *
 * @param lexiconVersion the version these rows belong to, from 1
 * @param lexicon ACTIVE lexicon entries
 * @param restrictedNames ACTIVE restricted names
 * @param vocabularies benign vocabulary, one value per source
 * @param profiles ACTIVE policy profiles, one version per name
 */
public record SnapshotData(
        long lexiconVersion,
        List<LexiconEntry> lexicon,
        List<RestrictedName> restrictedNames,
        List<BenignVocabulary> vocabularies,
        List<PolicyProfile> profiles) {

    public SnapshotData {
        lexicon = List.copyOf(lexicon);
        restrictedNames = List.copyOf(restrictedNames);
        vocabularies = List.copyOf(vocabularies);
        profiles = List.copyOf(profiles);
    }

    /** The versions these rows are at, to compare with {@link SnapshotSource#currentVersion()}. */
    public SnapshotVersion version() {
        Map<String, Long> policies = new HashMap<>();
        for (PolicyProfile profile : profiles) {
            policies.put(profile.name(), profile.version());
        }
        return new SnapshotVersion(lexiconVersion, policies);
    }

    @Override
    public String toString() {
        return "SnapshotData[lexiconVersion=" + lexiconVersion + ", lexicon=" + lexicon.size() + ", restrictedNames="
                + restrictedNames.size() + ", vocabularies=" + vocabularies.size() + ", profiles=" + profiles.size()
                + "]";
    }
}
