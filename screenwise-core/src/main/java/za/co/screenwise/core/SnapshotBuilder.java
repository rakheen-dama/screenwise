package za.co.screenwise.core;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.RestrictedName;
import za.co.screenwise.core.match.LexiconMatcher;
import za.co.screenwise.core.match.RestrictedNameMatcher;
import za.co.screenwise.core.normalise.DefaultNormaliser;
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.policy.PolicyProfile;
import za.co.screenwise.core.vocab.VocabularyIndex;

/**
 * Builds an {@link EngineSnapshot} from parsed data: rows from the T-004 loaders or, later, from
 * the database. Terms, names and vocabulary go through the snapshot's own normaliser, so they
 * compare like for like with input.
 *
 * <p>Defaults: {@link DefaultNormaliser}, no data, the {@linkplain PolicyProfile#defaultProfile()
 * default profile}, {@link ModelScorer#NONE} and {@link ExemplarSimilarity#NONE}. A builder is used
 * by one thread; what it builds is shared freely.
 */
public final class SnapshotBuilder {

    private final long lexiconVersion;
    private int maxCandidates = DefaultNormaliser.DEFAULT_MAX_CANDIDATES;
    private List<LexiconEntry> lexicon = List.of();
    private List<RestrictedName> restrictedNames = List.of();
    private List<BenignVocabulary> vocabularies = List.of();
    private List<PolicyProfile> profiles = List.of(PolicyProfile.defaultProfile());
    private ModelScorer model = ModelScorer.NONE;
    private ExemplarSimilarity similarity = ExemplarSimilarity.NONE;

    /** @param lexiconVersion version of the whole data set, from 1; checked by {@link #build()} */
    public SnapshotBuilder(long lexiconVersion) {
        this.lexiconVersion = lexiconVersion;
    }

    /**
     * Cap on normalised candidates per input, primary included; {@link DefaultNormaliser#DEFAULT_MAX_CANDIDATES} by default.
     *
     * @throws IllegalArgumentException if below 1
     */
    public SnapshotBuilder maxCandidates(int maxCandidates) {
        if (maxCandidates < 1) {
            throw new IllegalArgumentException("maxCandidates must be at least 1");
        }
        this.maxCandidates = maxCandidates;
        return this;
    }

    /** ACTIVE entries are matched; others are ignored. */
    public SnapshotBuilder lexicon(List<LexiconEntry> entries) {
        this.lexicon = List.copyOf(entries);
        return this;
    }

    /** ACTIVE entries are matched; others are ignored. */
    public SnapshotBuilder restrictedNames(List<RestrictedName> names) {
        this.restrictedNames = List.copyOf(names);
        return this;
    }

    public SnapshotBuilder vocabularies(List<BenignVocabulary> vocabularies) {
        this.vocabularies = List.copyOf(vocabularies);
        return this;
    }

    /** Replaces the default profile; names must be distinct. */
    public SnapshotBuilder profiles(List<PolicyProfile> profiles) {
        this.profiles = List.copyOf(profiles);
        return this;
    }

    public SnapshotBuilder model(ModelScorer model) {
        this.model = Objects.requireNonNull(model, "model");
        return this;
    }

    public SnapshotBuilder similarity(ExemplarSimilarity similarity) {
        this.similarity = Objects.requireNonNull(similarity, "similarity");
        return this;
    }

    /**
     * Builds the matchers and the vocabulary index. A failure names the component and, where one
     * row is at fault, its id and field, never a value: the message is logged when a reload fails.
     * A vocabulary token that normalises to nothing is left out, not refused ({@link VocabularyIndex#build}).
     *
     * @throws IllegalArgumentException if two profiles share a name, an ACTIVE entry has a spelling
     *     that normalises to nothing, or {@link EngineSnapshot} rejects the result
     */
    public EngineSnapshot build() {
        Map<String, PolicyProfile> byName = new HashMap<>();
        for (PolicyProfile profile : profiles) {
            if (byName.put(profile.name(), profile) != null) {
                throw new IllegalArgumentException("two policy profiles are named " + profile.name());
            }
        }
        Normaliser normaliser = new DefaultNormaliser(maxCandidates);
        // The lexicon matcher needs the vocabulary: benign words guard its fuzzy hits.
        VocabularyIndex vocabulary = VocabularyIndex.build(vocabularies, normaliser);
        return new EngineSnapshot(
                normaliser,
                component("lexicon", () -> LexiconMatcher.build(lexicon, normaliser, vocabulary)),
                component("restricted names", () -> RestrictedNameMatcher.build(restrictedNames, normaliser)),
                vocabulary,
                byName,
                lexiconVersion,
                model,
                similarity);
    }

    private static <T> T component(String name, Supplier<T> build) {
        try {
            return build.get();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(name + ": " + e.getMessage(), e);
        }
    }
}
