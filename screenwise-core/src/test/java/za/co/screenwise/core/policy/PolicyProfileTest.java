package za.co.screenwise.core.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Optional;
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

    private static final PolicyProfile PROFILE = PolicyProfile.defaultProfile();
    private static final Coverage FULL = new Coverage(3, 3);
    private static final Coverage NONE = new Coverage(3, 0);

    private static final Signal RESTRICTED = new Signal(
            SignalSource.RESTRICTED_NAME, Category.RESTRICTED_NAME, Severity.SEVERE, 1.0, new EvidenceRef("RN-1"));
    private static final Signal SEVERE = new Signal(
            SignalSource.LEXICON,
            Category.HATE_SPEECH,
            Optional.of(TargetGroup.RACE),
            Severity.SEVERE,
            1.0,
            new EvidenceRef("LEX-zz-0002"));
    private static final Signal FUZZY_SEVERE = new Signal(
            SignalSource.LEXICON_FUZZY,
            Category.HATE_SPEECH,
            Optional.of(TargetGroup.RACE),
            Severity.SEVERE,
            0.9,
            new EvidenceRef("LEX-zz-0002"));

    private static Signal lexicon(Severity severity) {
        return new Signal(SignalSource.LEXICON, Category.PROFANITY, severity, 1.0, new EvidenceRef("LEX-zz-0001"));
    }

    private static PolicyDecision decide(Coverage coverage, Signal... signals) {
        return PROFILE.decide(new PolicyInput(List.of(signals), coverage));
    }

    @Test
    void theDefaultProfileIsVersionOneAndReviewsBelowSixtyPercentCoverage() {
        assertThat(PROFILE.name()).isEqualTo("default");
        assertThat(PROFILE.version()).isEqualTo(1);
        assertThat(PROFILE.minimumCoverage()).isEqualTo(0.6);
    }

    @Test
    void noSignalsAndFullCoverageIsAConfidentAllow() {
        assertThat(decide(FULL)).isEqualTo(new PolicyDecision(Verdict.ALLOW, 1.0, List.of()));
    }

    @Test
    void ruleOneBlocksARestrictedName() {
        assertThat(decide(FULL, RESTRICTED))
                .isEqualTo(new PolicyDecision(Verdict.BLOCK, 1.0, List.of(ReasonCode.RESTRICTED_NAME)));
    }

    @Test
    void ruleTwoBlocksASevereLexiconHitExactOrFuzzy() {
        assertThat(decide(FULL, SEVERE).reasonCodes()).containsExactly(ReasonCode.LEXICON_SEVERE);
        assertThat(decide(FULL, FUZZY_SEVERE).verdict()).isEqualTo(Verdict.BLOCK);
    }

    @Test
    void theRuleFourStandInBlocksAHighLexiconHit() {
        assertThat(decide(FULL, lexicon(Severity.HIGH)))
                .isEqualTo(new PolicyDecision(Verdict.BLOCK, 1.0, List.of(ReasonCode.CATEGORY_THRESHOLD)));
    }

    @Test
    void lowAndMediumHitsDoNotDecideYet() {
        // SKELETON: completed by T-025, whose thresholds block MEDIUM hate speech and review LOW in strict profiles.
        assertThat(decide(FULL, lexicon(Severity.LOW), lexicon(Severity.MEDIUM)).verdict())
                .isEqualTo(Verdict.ALLOW);
    }

    @Test
    void everyBlockingRuleAddsItsCodeInRuleOrder() {
        assertThat(decide(FULL, lexicon(Severity.HIGH), SEVERE, RESTRICTED).reasonCodes())
                .containsExactly(ReasonCode.RESTRICTED_NAME, ReasonCode.LEXICON_SEVERE, ReasonCode.CATEGORY_THRESHOLD);
    }

    @Test
    void aBlockOutranksTheUncertaintyRuleAndOnlyBlockingCodesAreGiven() {
        assertThat(decide(NONE, RESTRICTED))
                .isEqualTo(new PolicyDecision(Verdict.BLOCK, 1.0, List.of(ReasonCode.RESTRICTED_NAME)));
    }

    @Test
    void ruleFiveReviewsLowCoverageWithTheCoverageAsConfidence() {
        assertThat(decide(new Coverage(4, 1)))
                .isEqualTo(new PolicyDecision(Verdict.REVIEW, 0.25, List.of(ReasonCode.UNCERTAIN)));
        assertThat(decide(new Coverage(0, 0)).verdict()).isEqualTo(Verdict.REVIEW);
    }

    @ParameterizedTest(name = "{1} of {0} known -> {2}")
    @CsvSource({"100, 59, REVIEW", "100, 60, ALLOW", "100, 61, ALLOW", "5, 3, ALLOW", "5, 2, REVIEW"})
    void theCoverageThresholdIsInclusive(int words, int known, Verdict expected) {
        assertThat(decide(new Coverage(words, known)).verdict()).isEqualTo(expected);
    }

    @Test
    void profilesValidateTheirSettings() {
        assertThatThrownBy(() -> new PolicyProfile(" ", 1, 0.6)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PolicyProfile("p", 0, 0.6)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PolicyProfile("p", 1, 1.1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PolicyProfile("p", 1, Double.NaN)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PolicyDecision(Verdict.BLOCK, 1.0, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PolicyDecision(Verdict.ALLOW, 1.5, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PolicyDecision(Verdict.ALLOW, Double.NaN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
