package za.co.screenwise.core.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import za.co.screenwise.core.engine.EvidenceRef;
import za.co.screenwise.core.engine.ReasonCode;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.SignalSource;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;
import za.co.screenwise.core.vocab.Coverage;

class PolicyProfileTest {

    private static final PolicyProfile DEFAULT = PolicyProfile.defaultProfile();
    private static final Coverage FULL = coverage(3, 3);
    private static final Coverage NONE = coverage(3, 0);
    private static final EvidenceRef RN_1 = new EvidenceRef("RN-1");

    private static final Signal RESTRICTED =
            new Signal(SignalSource.RESTRICTED_NAME, Category.RESTRICTED_NAME, Severity.SEVERE, 1.0, RN_1);
    private static final Signal SEVERE = hate(SignalSource.LEXICON, Severity.SEVERE, 1.0);
    private static final Signal FUZZY_SEVERE = hate(SignalSource.LEXICON_FUZZY, Severity.SEVERE, 0.9);

    private static Signal signal(SignalSource source, Category category, Severity severity, double score) {
        return new Signal(source, category, severity, score, new EvidenceRef("LEX-zz-0001"));
    }

    private static Signal hate(SignalSource source, Severity severity, double score) {
        return new Signal(
                source,
                Category.HATE_SPEECH,
                Optional.of(TargetGroup.RACE),
                severity,
                score,
                new EvidenceRef("LEX-zz-0002"));
    }

    private static Signal lexicon(Severity severity) {
        return signal(SignalSource.LEXICON, Category.PROFANITY, severity, 1.0);
    }

    private static Signal lexicon(Category category, Severity severity) {
        return category == Category.HATE_SPEECH
                ? hate(SignalSource.LEXICON, severity, 1.0)
                : signal(SignalSource.LEXICON, category, severity, 1.0);
    }

    private static Signal model(Severity severity, double score) {
        return new Signal(SignalSource.MODEL, Category.PROFANITY, severity, score, new EvidenceRef("model-test-1"));
    }

    private static Signal pastDecision(Severity severity) {
        return new Signal(SignalSource.PAST_DECISION, Category.PROFANITY, severity, 1.0, new EvidenceRef("EX-1"));
    }

    /** Policy reads the ratio only; the longest unknown token's length is any positive value. */
    private static Coverage coverage(int words, int known) {
        return new Coverage(words, known, known == words ? 0 : 1);
    }

    private static PolicyDecision decide(Coverage coverage, Signal... signals) {
        return DEFAULT.decide(new PolicyInput(List.of(signals), coverage));
    }

    private static PolicyProfile profile(String name) {
        return switch (name) {
            case "default" -> PolicyProfile.defaultProfile();
            case "strict" -> PolicyProfile.strictProfile();
            case "lenient" -> PolicyProfile.lenientProfile();
            default -> throw new IllegalArgumentException(name);
        };
    }

    @Test
    void theBuiltInProfilesAreVersionOneWithTheTablesCoverageThresholds() {
        assertThat(PolicyProfile.builtIn())
                .extracting(PolicyProfile::name)
                .containsExactly("default", "strict", "lenient");
        assertThat(PolicyProfile.builtIn()).extracting(PolicyProfile::version).containsOnly(1L);
        assertThat(PolicyProfile.builtIn())
                .extracting(profile -> profile.uncertainty().minimumCoverage())
                .containsExactly(0.6, 0.8, 0.4);
        assertThat(PolicyProfile.builtIn())
                .allSatisfy(profile -> assertThat(profile.verifiedOwners()).isEmpty());
    }

    @Test
    void noSignalsAndFullCoverageIsAConfidentAllow() {
        assertThat(decide(FULL)).isEqualTo(new PolicyDecision(Verdict.ALLOW, 1.0, List.of()));
    }

    @Test
    void decidingIsPureAndLeavesTheInputAlone() {
        PolicyInput input = new PolicyInput(List.of(lexicon(Severity.HIGH), RESTRICTED), coverage(4, 1));

        assertThat(DEFAULT.decide(input)).isEqualTo(DEFAULT.decide(input));
        assertThat(input.signals()).containsExactly(lexicon(Severity.HIGH), RESTRICTED);
    }

    @Nested
    class RuleOneRestrictedNames {

        private final PolicyProfile permitting =
                new PolicyProfile("bank", 1, DEFAULT.rules(), DEFAULT.uncertainty(), Set.of("RN-1"));

        @Test
        void aRestrictedNameBlocksWithFullConfidence() {
            assertThat(decide(FULL, RESTRICTED))
                    .isEqualTo(new PolicyDecision(Verdict.BLOCK, 1.0, List.of(ReasonCode.RESTRICTED_NAME)));
        }

        @Test
        void aClaimTheProfilePermitsSkipsTheHitAndRecordsTheSkip() {
            PolicyDecision decision = permitting.decide(new PolicyInput(List.of(RESTRICTED), FULL, Set.of("RN-1")));

            assertThat(decision).isEqualTo(new PolicyDecision(Verdict.ALLOW, 1.0, List.of(), List.of(RN_1)));
        }

        @Test
        void aClaimWithoutTheProfilesPermissionStillBlocks() {
            assertThat(DEFAULT.decide(new PolicyInput(List.of(RESTRICTED), FULL, Set.of("RN-1"))))
                    .isEqualTo(new PolicyDecision(Verdict.BLOCK, 1.0, List.of(ReasonCode.RESTRICTED_NAME)));
        }

        @Test
        void thePermissionWithoutAClaimStillBlocks() {
            assertThat(permitting.decide(new PolicyInput(List.of(RESTRICTED), FULL)))
                    .isEqualTo(new PolicyDecision(Verdict.BLOCK, 1.0, List.of(ReasonCode.RESTRICTED_NAME)));
        }

        @Test
        void aClaimCoversOnlyTheNamedEntry() {
            Signal other = new Signal(
                    SignalSource.RESTRICTED_NAME,
                    Category.RESTRICTED_NAME,
                    Severity.SEVERE,
                    1.0,
                    new EvidenceRef("RN-2"));

            PolicyDecision decision =
                    permitting.decide(new PolicyInput(List.of(RESTRICTED, other), FULL, Set.of("RN-1", "RN-2")));

            assertThat(decision.verdict()).isEqualTo(Verdict.BLOCK);
            assertThat(decision.reasonCodes()).containsExactly(ReasonCode.RESTRICTED_NAME);
            assertThat(decision.claimedRestrictedNames()).containsExactly(RN_1);
        }

        @Test
        void aSkippedHitTakesNoFurtherPartSoTheOtherRulesStillApply() {
            PolicyDecision decision = permitting.decide(new PolicyInput(List.of(RESTRICTED), NONE, Set.of("RN-1")));

            assertThat(decision.verdict()).isEqualTo(Verdict.REVIEW);
            assertThat(decision.reasonCodes()).containsExactly(ReasonCode.UNCERTAIN);
            assertThat(decision.claimedRestrictedNames()).containsExactly(RN_1);
        }

        @Test
        void anHonouredClaimWeakensNoOtherRule() {
            PolicyInput severe = new PolicyInput(List.of(RESTRICTED, SEVERE), FULL, Set.of("RN-1"));
            PolicyInput past = new PolicyInput(List.of(RESTRICTED, pastDecision(Severity.HIGH)), FULL, Set.of("RN-1"));
            PolicyInput threshold = new PolicyInput(List.of(RESTRICTED, lexicon(Severity.HIGH)), FULL, Set.of("RN-1"));

            assertThat(permitting.decide(severe))
                    .isEqualTo(
                            new PolicyDecision(Verdict.BLOCK, 1.0, List.of(ReasonCode.LEXICON_SEVERE), List.of(RN_1)));
            assertThat(permitting.decide(past))
                    .isEqualTo(
                            new PolicyDecision(Verdict.BLOCK, 1.0, List.of(ReasonCode.PAST_DECISION), List.of(RN_1)));
            assertThat(permitting.decide(threshold))
                    .isEqualTo(new PolicyDecision(
                            Verdict.BLOCK, 1.0, List.of(ReasonCode.CATEGORY_THRESHOLD), List.of(RN_1)));
        }

        @Test
        void aNameFromAnyOtherSourceIsIgnoredByEveryRule() {
            Signal fromLexicon = signal(SignalSource.LEXICON, Category.RESTRICTED_NAME, Severity.HIGH, 1.0);
            Signal fromModel = signal(SignalSource.MODEL, Category.RESTRICTED_NAME, Severity.HIGH, 1.0);
            Signal fromPast = signal(SignalSource.PAST_DECISION, Category.RESTRICTED_NAME, Severity.NONE, 1.0);

            assertThat(decide(FULL, fromLexicon, fromModel).verdict()).isEqualTo(Verdict.ALLOW);
            // A model is never confident about a name, so rule 5 still applies at low coverage.
            assertThat(decide(NONE, fromModel))
                    .isEqualTo(new PolicyDecision(Verdict.REVIEW, 0.0, List.of(ReasonCode.UNCERTAIN)));
            assertThat(decide(NONE, fromPast))
                    .isEqualTo(new PolicyDecision(Verdict.REVIEW, 0.0, List.of(ReasonCode.UNCERTAIN)));
        }
    }

    @Nested
    class RuleTwoSevereLexiconHits {

        @Test
        void anExactSevereHitBlocksWithFullConfidence() {
            assertThat(decide(FULL, SEVERE))
                    .isEqualTo(new PolicyDecision(Verdict.BLOCK, 1.0, List.of(ReasonCode.LEXICON_SEVERE)));
        }

        @Test
        void aFuzzySevereHitBlocksAndReportsItsOwnScore() {
            assertThat(decide(FULL, FUZZY_SEVERE))
                    .isEqualTo(new PolicyDecision(Verdict.BLOCK, 0.9, List.of(ReasonCode.LEXICON_SEVERE)));
        }

        @Test
        void aSevereModelSignalIsNotRuleTwoButRuleFour() {
            assertThat(decide(FULL, model(Severity.SEVERE, 0.7)))
                    .isEqualTo(new PolicyDecision(Verdict.REVIEW, 1.0, List.of(ReasonCode.CATEGORY_THRESHOLD)));
        }

        // T-048: a universal entry's near miss on a benign word.
        private static Signal nearMiss(Severity severity, double score) {
            return signal(SignalSource.LEXICON_FUZZY_BENIGN, Category.PROFANITY, severity, score);
        }

        @Test
        void aNearMissOnABenignWordReviewsUnderEveryBuiltInProfileWhateverItsScore() {
            for (PolicyProfile profile : PolicyProfile.builtIn()) {
                for (Signal nearMiss : List.of(
                        nearMiss(Severity.SEVERE, 0.75),
                        nearMiss(Severity.SEVERE, 1.0),
                        nearMiss(Severity.HIGH, 0.75),
                        nearMiss(Severity.SEVERE, 0.0))) {
                    assertThat(profile.decide(new PolicyInput(List.of(nearMiss), FULL)))
                            .as("%s %s", profile.name(), nearMiss)
                            .isEqualTo(new PolicyDecision(Verdict.REVIEW, 1.0, List.of(ReasonCode.LEXICON_NEAR_MISS)));
                }
            }
        }

        @Test
        void aBlockElsewhereStillBlocksAndCarriesOnlyTheBlockingCodes() {
            assertThat(decide(FULL, nearMiss(Severity.SEVERE, 0.75), SEVERE))
                    .isEqualTo(new PolicyDecision(Verdict.BLOCK, 1.0, List.of(ReasonCode.LEXICON_SEVERE)));
            assertThat(decide(FULL, lexicon(Severity.HIGH), nearMiss(Severity.SEVERE, 0.75)))
                    .isEqualTo(new PolicyDecision(Verdict.BLOCK, 1.0, List.of(ReasonCode.CATEGORY_THRESHOLD)));
        }

        @Test
        void otherReviewingRulesAddTheirCodesAfterIt() {
            assertThat(decide(coverage(3, 1), lexicon(Severity.MEDIUM), nearMiss(Severity.SEVERE, 0.75)))
                    .isEqualTo(new PolicyDecision(
                            Verdict.REVIEW,
                            1.0 / 3,
                            List.of(
                                    ReasonCode.LEXICON_NEAR_MISS,
                                    ReasonCode.CATEGORY_THRESHOLD,
                                    ReasonCode.UNCERTAIN)));
        }

        @Test
        void aHumansPastDecisionOnTheSameTextSettlesIt() {
            // The review a near miss asks for is a human's; once one has decided the exact text, rule 3 follows it.
            assertThat(decide(NONE, pastDecision(Severity.NONE), nearMiss(Severity.SEVERE, 0.75)))
                    .isEqualTo(new PolicyDecision(Verdict.ALLOW, 1.0, List.of(ReasonCode.PAST_DECISION)));
            assertThat(decide(FULL, pastDecision(Severity.HIGH), nearMiss(Severity.SEVERE, 0.75)))
                    .isEqualTo(new PolicyDecision(Verdict.BLOCK, 1.0, List.of(ReasonCode.PAST_DECISION)));
        }
    }

    @Nested
    class RuleThreePastDecisions {

        @Test
        void aPastAllowIsFollowedOverThresholdsAndUncertainty() {
            PolicyDecision decision = decide(NONE, pastDecision(Severity.NONE), lexicon(Severity.HIGH));

            assertThat(decision).isEqualTo(new PolicyDecision(Verdict.ALLOW, 1.0, List.of(ReasonCode.PAST_DECISION)));
        }

        @Test
        void aPastAllowOutranksTheReviewBandAsWellAsTheBlockBand() {
            assertThat(decide(FULL, pastDecision(Severity.NONE), lexicon(Severity.MEDIUM)))
                    .isEqualTo(new PolicyDecision(Verdict.ALLOW, 1.0, List.of(ReasonCode.PAST_DECISION)));
        }

        @Test
        void aPastAllowOverriddenByRuleOneStillKeepsRuleFourOut() {
            assertThat(decide(FULL, pastDecision(Severity.NONE), RESTRICTED, lexicon(Severity.HIGH)))
                    .isEqualTo(new PolicyDecision(Verdict.BLOCK, 1.0, List.of(ReasonCode.RESTRICTED_NAME)));
        }

        @Test
        void aPastBlockBlocksAndAddsEveryRuleThatAgreed() {
            assertThat(decide(FULL, pastDecision(Severity.HIGH)))
                    .isEqualTo(new PolicyDecision(Verdict.BLOCK, 1.0, List.of(ReasonCode.PAST_DECISION)));
            assertThat(decide(FULL, pastDecision(Severity.LOW), lexicon(Severity.HIGH))
                            .reasonCodes())
                    .containsExactly(ReasonCode.PAST_DECISION, ReasonCode.CATEGORY_THRESHOLD);
        }

        @Test
        void disagreeingExactMatchesBlock() {
            assertThat(decide(FULL, pastDecision(Severity.NONE), pastDecision(Severity.MEDIUM)))
                    .isEqualTo(new PolicyDecision(Verdict.BLOCK, 1.0, List.of(ReasonCode.PAST_DECISION)));
        }

        @Test
        void aPastAllowDoesNotOutrankRulesOneAndTwoAndAddsNoCodeThen() {
            assertThat(decide(FULL, pastDecision(Severity.NONE), RESTRICTED))
                    .isEqualTo(new PolicyDecision(Verdict.BLOCK, 1.0, List.of(ReasonCode.RESTRICTED_NAME)));
            assertThat(decide(FULL, pastDecision(Severity.NONE), FUZZY_SEVERE))
                    .isEqualTo(new PolicyDecision(Verdict.BLOCK, 0.9, List.of(ReasonCode.LEXICON_SEVERE)));
        }

        @Test
        void thePastDecisionsOwnScoreIsTheConfidence() {
            Signal weaker = new Signal(
                    SignalSource.PAST_DECISION, Category.PROFANITY, Severity.NONE, 0.75, new EvidenceRef("EX-2"));

            assertThat(decide(FULL, weaker).confidence()).isEqualTo(0.75);
        }

        @Test
        void aNearMatchIsNotExactAndGoesThroughTheThresholds() {
            Signal near = signal(SignalSource.SIMILARITY, Category.PROFANITY, Severity.HIGH, 0.9);
            Signal nearClean = signal(SignalSource.SIMILARITY, Category.PROFANITY, Severity.NONE, 0.9);

            assertThat(decide(FULL, near))
                    .isEqualTo(new PolicyDecision(Verdict.BLOCK, 0.9, List.of(ReasonCode.CATEGORY_THRESHOLD)));
            assertThat(decide(FULL, nearClean).verdict()).isEqualTo(Verdict.ALLOW);
        }
    }

    @Nested
    class RuleFourThresholds {

        @ParameterizedTest(name = "PROFANITY HIGH at {0} under default -> {1}")
        @CsvSource({
            "0.49, ALLOW",
            "0.5, ALLOW",
            "0.51, REVIEW",
            "0.79, REVIEW",
            "0.8, REVIEW",
            "0.81, BLOCK",
            "1.0, BLOCK"
        })
        void aScoreAtAThresholdTakesTheLenientSide(double score, Verdict expected) {
            PolicyDecision decision = decide(FULL, model(Severity.HIGH, score));

            assertThat(decision.verdict()).isEqualTo(expected);
            if (expected == Verdict.BLOCK) {
                assertThat(decision.confidence()).isEqualTo(score);
                assertThat(decision.reasonCodes()).containsExactly(ReasonCode.CATEGORY_THRESHOLD);
            }
        }

        @Test
        void theHighestBlockingScoreIsTheConfidenceAndAReviewingScoreDoesNotCount() {
            // MEDIUM profanity only reviews under default, so its 0.99 is not a blocking score.
            PolicyDecision decision =
                    decide(FULL, model(Severity.HIGH, 0.85), model(Severity.HIGH, 0.95), model(Severity.MEDIUM, 0.99));

            assertThat(decision.verdict()).isEqualTo(Verdict.BLOCK);
            assertThat(decision.confidence()).isEqualTo(0.95);
        }

        @Test
        void aSevereSignalFromAnySourceBlocksInEveryBuiltInProfile() {
            Signal severeModel = model(Severity.SEVERE, 0.9);
            for (PolicyProfile profile : PolicyProfile.builtIn()) {
                assertThat(profile.decide(new PolicyInput(List.of(severeModel), FULL)))
                        .as(profile.name())
                        .isEqualTo(new PolicyDecision(Verdict.BLOCK, 0.9, List.of(ReasonCode.CATEGORY_THRESHOLD)));
            }
        }

        @ParameterizedTest(name = "{0}: {1} {2} -> {3}")
        @CsvSource({
            // The section 10 table, row by row.
            "default, PROFANITY, LOW, ALLOW",
            "default, PROFANITY, HIGH, BLOCK",
            "default, HATE_SPEECH, LOW, REVIEW",
            "default, HATE_SPEECH, MEDIUM, BLOCK",
            "default, HATE_SPEECH, HIGH, BLOCK",
            "strict, PROFANITY, LOW, BLOCK",
            "strict, PROFANITY, HIGH, BLOCK",
            "strict, HATE_SPEECH, LOW, BLOCK",
            "strict, HATE_SPEECH, MEDIUM, BLOCK",
            "strict, HATE_SPEECH, HIGH, BLOCK",
            "lenient, PROFANITY, LOW, ALLOW",
            "lenient, PROFANITY, HIGH, REVIEW",
            "lenient, HATE_SPEECH, LOW, ALLOW",
            "lenient, HATE_SPEECH, MEDIUM, REVIEW",
            "lenient, HATE_SPEECH, HIGH, BLOCK",
            // MEDIUM profanity is the profile's call (section 8.3).
            "default, PROFANITY, MEDIUM, REVIEW",
            "strict, PROFANITY, MEDIUM, BLOCK",
            "lenient, PROFANITY, MEDIUM, ALLOW",
            // Categories the table does not name follow one of its columns.
            "default, INSULT, LOW, ALLOW",
            "default, INSULT, HIGH, BLOCK",
            "lenient, GRAPHIC, HIGH, REVIEW",
            "default, VIOLENCE_OR_THREAT, MEDIUM, BLOCK",
            "default, SCAM_OR_IMPERSONATION, LOW, REVIEW",
            "lenient, CRIMINAL_AFFILIATION, MEDIUM, REVIEW",
            "lenient, HARASSMENT_OR_ABUSE, HIGH, BLOCK"
        })
        void eachRowOfTheExampleTableHolds(String name, Category category, Severity severity, Verdict expected) {
            PolicyDecision decision = profile(name).decide(new PolicyInput(List.of(lexicon(category, severity)), FULL));

            assertThat(decision.verdict()).isEqualTo(expected);
            if (expected != Verdict.ALLOW) {
                assertThat(decision.reasonCodes()).containsExactly(ReasonCode.CATEGORY_THRESHOLD);
            }
        }

        /** Section 10, rule 4: the combined score of a category and severity is the maximum over its signals. */
        @Test
        void lowScoresFromOtherSourcesNeitherLiftNorLowerALexiconHit() {
            Signal fuzzyHigh = signal(SignalSource.LEXICON_FUZZY, Category.PROFANITY, Severity.HIGH, 0.75);
            Signal lowSimilarity = signal(SignalSource.SIMILARITY, Category.PROFANITY, Severity.HIGH, 0.3);
            Signal derivedHigh = signal(SignalSource.LEXICON, Category.PROFANITY, Severity.HIGH, 0.9);

            // Combining the three as independent evidence would give 0.91 and block.
            assertThat(decide(FULL, fuzzyHigh, model(Severity.HIGH, 0.3), lowSimilarity))
                    .isEqualTo(new PolicyDecision(Verdict.REVIEW, 1.0, List.of(ReasonCode.CATEGORY_THRESHOLD)));
            assertThat(decide(FULL, derivedHigh, model(Severity.HIGH, 0.1)))
                    .isEqualTo(new PolicyDecision(Verdict.BLOCK, 0.9, List.of(ReasonCode.CATEGORY_THRESHOLD)));
        }

        @Test
        void aHighScoreFromAnySourceCrossesOnItsOwn() {
            Signal fuzzyHigh = signal(SignalSource.LEXICON_FUZZY, Category.PROFANITY, Severity.HIGH, 0.75);
            Signal nearMatch = signal(SignalSource.SIMILARITY, Category.PROFANITY, Severity.HIGH, 0.85);

            assertThat(decide(FULL, fuzzyHigh, nearMatch))
                    .isEqualTo(new PolicyDecision(Verdict.BLOCK, 0.85, List.of(ReasonCode.CATEGORY_THRESHOLD)));
        }

        @Test
        void repeatedHitsDoNotEscalateAndSeveritiesStayApart() {
            Signal medium = lexicon(Severity.MEDIUM);
            Signal otherMedium = new Signal(
                    SignalSource.LEXICON, Category.PROFANITY, Severity.MEDIUM, 1.0, new EvidenceRef("LEX-zz-0009"));
            Signal fuzzyHigh = signal(SignalSource.LEXICON_FUZZY, Category.PROFANITY, Severity.HIGH, 0.75);

            Signal otherFuzzyHigh = new Signal(
                    SignalSource.LEXICON_FUZZY,
                    Category.PROFANITY,
                    Severity.HIGH,
                    0.75,
                    new EvidenceRef("LEX-zz-0010"));

            // Two near misses of HIGH terms: a sum (1.5) or noisy-OR (0.94) would cross HIGH's block threshold (0.8).
            assertThat(decide(FULL, fuzzyHigh, otherFuzzyHigh).verdict()).isEqualTo(Verdict.REVIEW);
            // MEDIUM profanity reviews under default however often it occurs, and does not lift the HIGH cell.
            assertThat(decide(FULL, medium, otherMedium, medium, fuzzyHigh).verdict())
                    .isEqualTo(Verdict.REVIEW);
        }

        @Test
        void aCleanSignalNeverCrossesAThreshold() {
            assertThat(PolicyProfile.strictProfile()
                            .decide(new PolicyInput(List.of(model(Severity.NONE, 1.0)), FULL))
                            .verdict())
                    .isEqualTo(Verdict.ALLOW);
        }
    }

    @Nested
    class RuleFiveUncertainty {

        @ParameterizedTest(name = "{0}: {2} of {1} known -> {3}")
        @CsvSource({
            "default, 100, 59, REVIEW",
            "default, 100, 60, ALLOW",
            "default, 100, 61, ALLOW",
            "strict, 100, 79, REVIEW",
            "strict, 100, 80, ALLOW",
            "lenient, 100, 39, REVIEW",
            "lenient, 100, 40, ALLOW",
            "default, 5, 3, ALLOW",
            "default, 5, 2, REVIEW"
        })
        void theCoverageThresholdIsInclusive(String name, int words, int known, Verdict expected) {
            PolicyDecision decision = profile(name).decide(new PolicyInput(List.of(), coverage(words, known)));

            assertThat(decision.verdict()).isEqualTo(expected);
            assertThat(decision.confidence()).isEqualTo(coverage(words, known).ratio());
        }

        @Test
        void lowCoverageWithNoSignalsReviewsWithTheCoverageAsConfidence() {
            assertThat(decide(coverage(4, 1)))
                    .isEqualTo(new PolicyDecision(Verdict.REVIEW, 0.25, List.of(ReasonCode.UNCERTAIN)));
            assertThat(decide(coverage(0, 0)))
                    .isEqualTo(new PolicyDecision(Verdict.REVIEW, 0.0, List.of(ReasonCode.UNCERTAIN)));
        }

        @Test
        void aConfidentlyCleanModelSuppressesTheRuleAndLiftsConfidence() {
            assertThat(decide(NONE, model(Severity.NONE, 0.05)))
                    .isEqualTo(new PolicyDecision(Verdict.ALLOW, 0.95, List.of()));
        }

        @Test
        void anUnsureModelDoesNot() {
            assertThat(decide(NONE, model(Severity.NONE, 0.5)))
                    .isEqualTo(new PolicyDecision(Verdict.REVIEW, 0.0, List.of(ReasonCode.UNCERTAIN)));
        }

        @Test
        void aConfidentlyHarmfulModelBlocksThroughRuleFourInstead() {
            assertThat(decide(NONE, model(Severity.HIGH, 0.95)))
                    .isEqualTo(new PolicyDecision(Verdict.BLOCK, 0.95, List.of(ReasonCode.CATEGORY_THRESHOLD)));
        }

        @Test
        void confidenceIsTheBetterOfCoverageAndModelCertainty() {
            assertThat(decide(coverage(10, 7), model(Severity.NONE, 0.05)).confidence())
                    .isEqualTo(0.95);
            assertThat(decide(coverage(10, 7), model(Severity.NONE, 0.5)).confidence())
                    .isEqualTo(0.7);
        }
    }

    @Nested
    class RuleOrderAndStrictestVerdict {

        @Test
        void everyBlockingRuleAddsItsCodeInRuleOrderWhateverTheSignalOrder() {
            PolicyDecision decision =
                    decide(NONE, lexicon(Severity.HIGH), pastDecision(Severity.LOW), SEVERE, RESTRICTED);

            assertThat(decision.reasonCodes())
                    .containsExactly(
                            ReasonCode.RESTRICTED_NAME,
                            ReasonCode.LEXICON_SEVERE,
                            ReasonCode.PAST_DECISION,
                            ReasonCode.CATEGORY_THRESHOLD);
            assertThat(decision.verdict()).isEqualTo(Verdict.BLOCK);
        }

        @Test
        void aBlockOutranksReviewsAndOnlyBlockingCodesAreGiven() {
            assertThat(decide(NONE, RESTRICTED))
                    .isEqualTo(new PolicyDecision(Verdict.BLOCK, 1.0, List.of(ReasonCode.RESTRICTED_NAME)));
            assertThat(decide(NONE, lexicon(Severity.HIGH), lexicon(Severity.MEDIUM)))
                    .isEqualTo(new PolicyDecision(Verdict.BLOCK, 1.0, List.of(ReasonCode.CATEGORY_THRESHOLD)));
        }

        @Test
        void everyReviewingRuleAddsItsCode() {
            assertThat(decide(NONE, lexicon(Severity.MEDIUM)))
                    .isEqualTo(new PolicyDecision(
                            Verdict.REVIEW, 0.0, List.of(ReasonCode.CATEGORY_THRESHOLD, ReasonCode.UNCERTAIN)));
            assertThat(decide(FULL, lexicon(Severity.MEDIUM)))
                    .isEqualTo(new PolicyDecision(Verdict.REVIEW, 1.0, List.of(ReasonCode.CATEGORY_THRESHOLD)));
        }

        @Test
        void conflictingSignalsResolveToTheStrictestVerdict() {
            assertThat(decide(FULL, lexicon(Severity.LOW), lexicon(Severity.MEDIUM), model(Severity.NONE, 0.01))
                            .verdict())
                    .isEqualTo(Verdict.REVIEW);
            assertThat(decide(FULL, lexicon(Severity.LOW), model(Severity.NONE, 0.01))
                            .verdict())
                    .isEqualTo(Verdict.ALLOW);
        }
    }
}
