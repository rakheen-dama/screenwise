package za.co.screenwise.core.policy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import za.co.screenwise.core.engine.Checks;
import za.co.screenwise.core.engine.EvidenceRef;
import za.co.screenwise.core.engine.ReasonCode;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.SignalSource;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;

/**
 * Versioned configuration that turns signals into a verdict (docs/design/09-policy-profiles.md,
 * ADR 0002). Rules are evaluated in order; the strictest verdict wins, and every rule that reached
 * that verdict adds its reason code. Immutable; {@link #decide} is pure, runs on locals and
 * allocates a handful of small objects: the decision, its code list and, only when an owner claim is
 * honoured, one list of skipped hits.
 *
 * <ol>
 *   <li>A restricted-name signal blocks ({@link ReasonCode#RESTRICTED_NAME}), unless the request
 *       claims verified ownership of that entry and {@link #verifiedOwners()} permits the claim; a
 *       skipped hit is recorded in {@link PolicyDecision#claimedRestrictedNames()}.
 *   <li>A SEVERE lexicon signal, exact or fuzzy, blocks ({@link ReasonCode#LEXICON_SEVERE}). A
 *       universal entry's near miss on a benign word ({@link
 *       za.co.screenwise.core.engine.SignalSource#LEXICON_FUZZY_BENIGN}) never blocks and never
 *       reaches rule 4: unless another rule blocks, the verdict is REVIEW ({@link
 *       ReasonCode#LEXICON_NEAR_MISS}). Like the rest of rule 2 it outranks rule 3, so a past ALLOW
 *       leaves it a REVIEW carrying only this code.
 *   <li>An exact match to a past human decision ({@link
 *       za.co.screenwise.core.engine.SignalSource#PAST_DECISION}) follows that decision ({@link
 *       ReasonCode#PAST_DECISION}): severity NONE allows, anything else blocks. It outranks rules 4
 *       and 5, not rules 1 and 2; when two exact matches disagree, the block wins.
 *   <li>Every other signal's score is held against the profile's {@link Thresholds} for its category
 *       and severity ({@link ReasonCode#CATEGORY_THRESHOLD}). The combined score per category and
 *       severity is the maximum over its signals, which crosses a threshold exactly when one signal
 *       does; T-026 replaces the combination. Signals in {@link Category#RESTRICTED_NAME} from any
 *       other source are ignored: only rule 1 decides names.
 *   <li>When coverage is below {@link Uncertainty#minimumCoverage()} and no model signal is
 *       {@linkplain Uncertainty#isConfident confident}, the input goes to REVIEW ({@link
 *       ReasonCode#UNCERTAIN}).
 * </ol>
 *
 * <p>Confidence: for a BLOCK, or an ALLOW that follows a past decision, the highest score among the
 * signals that produced the verdict. Otherwise the engine's grasp of the text: the larger of the
 * coverage ratio and the certainty of the most certain confident model. An ALLOW is therefore never
 * below the minimum coverage; for a REVIEW the number says how much of the text was understood.
 *
 * @param name how requests refer to the profile, never blank
 * @param version from 1; recorded with every decision
 * @param rules thresholds for every category but {@link Category#RESTRICTED_NAME}; copied
 * @param uncertainty rule 5's parameters
 * @param verifiedOwners restricted-name ids this profile lets a client claim ownership of
 *     (docs/design/08-restricted-names.md, "Permitted use"); copied
 */
public record PolicyProfile(
        String name,
        long version,
        Map<Category, SeverityThresholds> rules,
        Uncertainty uncertainty,
        Set<String> verifiedOwners) {

    // Placeholder bands for the built-in profiles, to tune on real data (section 13). A "Block" cell in the
    // section 10 table reviews above 0.5 and blocks above 0.8; a "Review" cell reviews above 0.5.
    private static final Thresholds BLOCK = Thresholds.of(0.5, 0.8);
    private static final Thresholds REVIEW = Thresholds.reviewAbove(0.5);
    private static final Thresholds PASS = Thresholds.PASS;
    private static final double MODEL_CONFIDENCE = 0.9;

    // The table names PROFANITY and HATE_SPEECH. These follow the PROFANITY column; every other category follows
    // HATE_SPEECH, because a threat, an accusation or a scam is closer to hate speech than to swearing.
    private static final Set<Category> PROFANITY_LIKE =
            EnumSet.of(Category.PROFANITY, Category.INSULT, Category.SEXUAL, Category.GRAPHIC);

    /**
     * Validates the components.
     *
     * @throws IllegalArgumentException if the name is blank, the version below 1, a category other
     *     than RESTRICTED_NAME has no thresholds, RESTRICTED_NAME has some, or a verified owner id is
     *     blank
     */
    public PolicyProfile {
        Checks.nonBlank(name, "name");
        if (version < 1) {
            throw new IllegalArgumentException("version must be at least 1");
        }
        Objects.requireNonNull(rules, "rules");
        Objects.requireNonNull(verifiedOwners, "verifiedOwners");
        if (rules.containsKey(Category.RESTRICTED_NAME)) {
            throw new IllegalArgumentException(
                    "category RESTRICTED_NAME takes no thresholds: rule 1 decides restricted names");
        }
        for (Category category : Category.values()) {
            if (category != Category.RESTRICTED_NAME && rules.get(category) == null) {
                throw new IllegalArgumentException("thresholds for category " + category + " are missing");
            }
        }
        // An EnumMap makes the hot-path lookup an array read; the view keeps the record immutable.
        rules = Collections.unmodifiableMap(new EnumMap<>(rules));
        Objects.requireNonNull(uncertainty, "uncertainty");
        verifiedOwners = Set.copyOf(verifiedOwners);
        for (String id : verifiedOwners) {
            if (id.isBlank()) {
                throw new IllegalArgumentException("verifiedOwners must not contain a blank id");
            }
        }
    }

    /** Starts a profile with no rules, no uncertainty parameters and no verified owners. */
    public static Builder builder(String name, long version) {
        return new Builder(name, version);
    }

    /**
     * The built-in {@code default} profile, version 1, from the section 10 table: PROFANITY LOW
     * allowed and HIGH blocked, HATE_SPEECH blocked at MEDIUM and above, review below 60% coverage.
     * Placeholder thresholds; the app's migration seeds it as data, and a test keeps the two equal.
     */
    public static PolicyProfile defaultProfile() {
        return fromTable(
                "default",
                SeverityThresholds.of(PASS, REVIEW, BLOCK, BLOCK),
                SeverityThresholds.of(REVIEW, BLOCK, BLOCK, BLOCK),
                0.6);
    }

    /**
     * The built-in {@code strict} profile (children, schools), version 1: every finding blocks,
     * review below 80% coverage. Placeholder thresholds.
     */
    public static PolicyProfile strictProfile() {
        return fromTable("strict", SeverityThresholds.all(BLOCK), SeverityThresholds.all(BLOCK), 0.8);
    }

    /**
     * The built-in {@code lenient} profile (adult community), version 1: PROFANITY HIGH reviewed,
     * HATE_SPEECH blocked at HIGH and above, review below 40% coverage. Placeholder thresholds.
     */
    public static PolicyProfile lenientProfile() {
        return fromTable(
                "lenient",
                SeverityThresholds.of(PASS, PASS, REVIEW, BLOCK),
                SeverityThresholds.of(PASS, REVIEW, BLOCK, BLOCK),
                0.4);
    }

    /** The three built-in profiles, {@code default} first. */
    public static List<PolicyProfile> builtIn() {
        return List.of(defaultProfile(), strictProfile(), lenientProfile());
    }

    private static PolicyProfile fromTable(
            String name, SeverityThresholds profanityLike, SeverityThresholds hateSpeechLike, double minimumCoverage) {
        Builder builder = builder(name, 1).uncertainty(new Uncertainty(minimumCoverage, MODEL_CONFIDENCE));
        for (Category category : Category.values()) {
            if (category != Category.RESTRICTED_NAME) {
                builder.rule(category, PROFANITY_LIKE.contains(category) ? profanityLike : hateSpeechLike);
            }
        }
        return builder.build();
    }

    /** Decides {@code input}. Pure. */
    public PolicyDecision decide(PolicyInput input) {
        boolean restricted = false;
        boolean severe = false;
        boolean nearMiss = false;
        boolean pastAllow = false;
        boolean pastBlock = false;
        boolean thresholdBlock = false;
        boolean thresholdReview = false;
        boolean modelConfident = false;
        double ruleBlockScore = 0.0;
        double thresholdBlockScore = 0.0;
        double pastAllowScore = 0.0;
        double coverage = input.coverage().ratio();
        double grasp = coverage;
        List<EvidenceRef> claimed = List.of();

        for (Signal signal : input.signals()) {
            if (signal.category() == Category.RESTRICTED_NAME && signal.source() != SignalSource.RESTRICTED_NAME) {
                continue; // Only the restricted-name list decides names; no model or exemplar has a say.
            }
            double score = signal.score();
            boolean decidedByAnEarlierRule = switch (signal.source()) {
                case RESTRICTED_NAME -> {
                    String id = signal.evidence().id();
                    if (verifiedOwners.contains(id)
                            && input.verifiedOwnerClaims().contains(id)) {
                        if (claimed.isEmpty()) {
                            claimed = new ArrayList<>(2);
                        }
                        claimed.add(signal.evidence());
                    } else {
                        restricted = true;
                        ruleBlockScore = Math.max(ruleBlockScore, score);
                    }
                    yield true;
                }
                case LEXICON, LEXICON_FUZZY -> {
                    if (signal.severity() != Severity.SEVERE) {
                        yield false;
                    }
                    severe = true;
                    ruleBlockScore = Math.max(ruleBlockScore, score);
                    yield true;
                }
                case LEXICON_FUZZY_BENIGN -> {
                    nearMiss = true;
                    yield true;
                }
                case PAST_DECISION -> {
                    if (signal.severity() == Severity.NONE) {
                        pastAllow = true;
                        pastAllowScore = Math.max(pastAllowScore, score);
                    } else {
                        pastBlock = true;
                        ruleBlockScore = Math.max(ruleBlockScore, score);
                    }
                    yield true;
                }
                case MODEL -> {
                    if (uncertainty.isConfident(score)) {
                        modelConfident = true;
                        grasp = Math.max(grasp, Uncertainty.certainty(score));
                    }
                    yield false;
                }
                case SIMILARITY -> false;
            };
            if (!decidedByAnEarlierRule) {
                switch (thresholdVerdict(signal)) {
                    case BLOCK -> {
                        thresholdBlock = true;
                        thresholdBlockScore = Math.max(thresholdBlockScore, score);
                    }
                    case REVIEW -> thresholdReview = true;
                    case ALLOW -> {}
                }
            }
        }

        // Rule 3 pre-empts rules 4 and 5 when a human allowed the text, unless another exact match blocked it. That
        // holds even when rule 1 or 2 then blocks: rule 4 was never reached, so it adds no code and no score.
        boolean followsPastAllow = pastAllow && !pastBlock;
        EnumSet<ReasonCode> codes = EnumSet.noneOf(ReasonCode.class);
        if (restricted) {
            codes.add(ReasonCode.RESTRICTED_NAME);
        }
        if (severe) {
            codes.add(ReasonCode.LEXICON_SEVERE);
        }
        if (pastBlock) {
            codes.add(ReasonCode.PAST_DECISION);
        }
        double blockScore = ruleBlockScore;
        if (thresholdBlock && !followsPastAllow) {
            codes.add(ReasonCode.CATEGORY_THRESHOLD);
            blockScore = Math.max(blockScore, thresholdBlockScore);
        }
        if (!codes.isEmpty()) {
            return new PolicyDecision(Verdict.BLOCK, blockScore, List.copyOf(codes), claimed);
        }
        if (nearMiss) {
            codes.add(ReasonCode.LEXICON_NEAR_MISS);
        }
        if (followsPastAllow) {
            // Rule 2 outranks rule 3, and rule 3 still keeps rules 4 and 5 out.
            return nearMiss
                    ? new PolicyDecision(Verdict.REVIEW, grasp, List.copyOf(codes), claimed)
                    : new PolicyDecision(Verdict.ALLOW, pastAllowScore, List.of(ReasonCode.PAST_DECISION), claimed);
        }
        if (thresholdReview) {
            codes.add(ReasonCode.CATEGORY_THRESHOLD);
        }
        if (coverage < uncertainty.minimumCoverage() && !modelConfident) {
            codes.add(ReasonCode.UNCERTAIN);
        }
        return new PolicyDecision(codes.isEmpty() ? Verdict.ALLOW : Verdict.REVIEW, grasp, List.copyOf(codes), claimed);
    }

    /** Rule 4 for one signal, never in the RESTRICTED_NAME category (the loop skips those). */
    private Verdict thresholdVerdict(Signal signal) {
        SeverityThresholds thresholds = rules.get(signal.category());
        // Every category but RESTRICTED_NAME has thresholds; the constructor guarantees it.
        return Objects.requireNonNull(thresholds).at(signal.severity()).verdictFor(signal.score());
    }

    /** Collects a profile's parts; validation happens in the record constructor. */
    public static final class Builder {

        private final String name;
        private final long version;
        private final Map<Category, SeverityThresholds> rules = new EnumMap<>(Category.class);
        private @Nullable Uncertainty uncertainty;
        private Set<String> verifiedOwners = Set.of();

        private Builder(String name, long version) {
            this.name = name;
            this.version = version;
        }

        /** Thresholds for one category, replacing any set before. */
        public Builder rule(Category category, SeverityThresholds thresholds) {
            rules.put(Objects.requireNonNull(category, "category"), Objects.requireNonNull(thresholds, "thresholds"));
            return this;
        }

        /** Rule 5's parameters; required. */
        public Builder uncertainty(Uncertainty uncertainty) {
            this.uncertainty = Objects.requireNonNull(uncertainty, "uncertainty");
            return this;
        }

        /** Restricted-name ids a client may claim ownership of; empty by default. */
        public Builder verifiedOwners(Set<String> verifiedOwners) {
            this.verifiedOwners = Set.copyOf(verifiedOwners);
            return this;
        }

        /**
         * Builds the profile.
         *
         * @throws NullPointerException if no uncertainty parameters were given
         * @throws IllegalArgumentException as {@link PolicyProfile#PolicyProfile}
         */
        public PolicyProfile build() {
            return new PolicyProfile(
                    name, version, rules, Objects.requireNonNull(uncertainty, "uncertainty"), verifiedOwners);
        }
    }
}
