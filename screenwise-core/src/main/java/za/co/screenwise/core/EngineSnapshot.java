package za.co.screenwise.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import za.co.screenwise.core.engine.ScreeningRequest;
import za.co.screenwise.core.engine.ScreeningResult;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.Versions;
import za.co.screenwise.core.match.LexiconMatch;
import za.co.screenwise.core.match.LexiconMatcher;
import za.co.screenwise.core.match.RestrictedNameMatch;
import za.co.screenwise.core.match.RestrictedNameMatcher;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.policy.PolicyDecision;
import za.co.screenwise.core.policy.PolicyInput;
import za.co.screenwise.core.policy.PolicyProfile;
import za.co.screenwise.core.vocab.Coverage;
import za.co.screenwise.core.vocab.VocabularyIndex;

/**
 * Everything the first call needs, built once and never changed (ADR 0003): the normaliser, the
 * matchers, the vocabulary, the policy profiles and the extension points, with the versions they
 * carry. A result comes from exactly one snapshot, so it states exactly one set of versions.
 * Build one with {@link SnapshotBuilder}.
 *
 * @param normaliser turns input into candidates
 * @param lexicon lexicon matcher
 * @param restrictedNames restricted-name matcher
 * @param vocabulary benign vocabulary
 * @param profiles policy profiles by name; copied
 * @param lexiconVersion version of the whole data set: lexicon, restricted names and vocabulary, from 1
 * @param model local classifier
 * @param similarity similarity to past decisions
 */
public record EngineSnapshot(
        Normaliser normaliser,
        LexiconMatcher lexicon,
        RestrictedNameMatcher restrictedNames,
        VocabularyIndex vocabulary,
        Map<String, PolicyProfile> profiles,
        long lexiconVersion,
        ModelScorer model,
        ExemplarSimilarity similarity) {

    /**
     * Validates the components.
     *
     * @throws IllegalArgumentException if the lexicon version is below 1, there is no profile, or a
     *     profile is filed under a name other than its own
     */
    public EngineSnapshot {
        Objects.requireNonNull(normaliser, "normaliser");
        Objects.requireNonNull(lexicon, "lexicon");
        Objects.requireNonNull(restrictedNames, "restrictedNames");
        Objects.requireNonNull(vocabulary, "vocabulary");
        profiles = Map.copyOf(profiles);
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(similarity, "similarity");
        if (lexiconVersion < 1) {
            throw new IllegalArgumentException("lexicon version must be at least 1");
        }
        if (profiles.isEmpty()) {
            throw new IllegalArgumentException("a snapshot needs at least one policy profile");
        }
        profiles.forEach((name, profile) -> {
            if (!name.equals(profile.name())) {
                throw new IllegalArgumentException("policy profile " + profile.name() + " is filed as " + name);
            }
        });
    }

    /**
     * Runs the Tier 1 pipeline on one request. Pure: reads this snapshot only.
     *
     * @throws IllegalArgumentException if the request names a policy profile this snapshot lacks
     */
    public ScreeningResult screen(ScreeningRequest request) {
        PolicyProfile profile = profiles.get(request.policyProfile());
        if (profile == null) {
            throw new IllegalArgumentException("unknown policy profile " + request.policyProfile());
        }
        List<NormalisedText> candidates = normaliser.normalise(request.text());
        NormalisedText primary = candidates.getFirst();

        // The matchers aggregate across candidates (one signal per occurrence); identical signals from any source
        // collapse here; rule 4 combines the rest per category and severity (design section 10, Signal aggregation).
        Set<Signal> signals = new LinkedHashSet<>();
        for (RestrictedNameMatch match : restrictedNames.match(candidates)) {
            signals.add(match.toSignal());
        }
        for (LexiconMatch match : lexicon.match(candidates)) {
            signals.add(match.toSignal());
        }
        signals.addAll(model.score(candidates));
        signals.addAll(similarity.similar(candidates));
        List<Signal> found = new ArrayList<>(signals);

        Coverage coverage = vocabulary.coverage(primary);
        PolicyDecision decision = profile.decide(new PolicyInput(found, coverage, request.verifiedOwnerClaims()));
        return new ScreeningResult(
                decision.verdict(),
                decision.confidence(),
                found,
                decision.reasonCodes(),
                new Versions(lexiconVersion, model.version(), profile.version()),
                primary.text(),
                decision.claimedRestrictedNames());
    }
}
