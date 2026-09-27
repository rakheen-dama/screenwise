package za.co.screenwise.core.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;

class ScreeningResultTest {

    private static final Versions VERSIONS = new Versions(412, "none", 17);
    private static final Signal SIGNAL =
            new Signal(SignalSource.LEXICON, Category.PROFANITY, Severity.HIGH, 1.0, new EvidenceRef("LEX-zz-0001"));

    private static final String NORMALISED = "zzbrand fan club";

    private static ScreeningResult allow(double confidence) {
        return new ScreeningResult(Verdict.ALLOW, confidence, List.of(), List.of(), VERSIONS, NORMALISED);
    }

    @Test
    void keepsEveryComponent() {
        var result = new ScreeningResult(
                Verdict.BLOCK, 0.97, List.of(SIGNAL), List.of(ReasonCode.LEXICON_SEVERE), VERSIONS, NORMALISED);

        assertThat(result.verdict()).isEqualTo(Verdict.BLOCK);
        assertThat(result.confidence()).isEqualTo(0.97);
        assertThat(result.signals()).containsExactly(SIGNAL);
        assertThat(result.reasonCodes()).containsExactly(ReasonCode.LEXICON_SEVERE);
        assertThat(result.versions()).isEqualTo(VERSIONS);
        assertThat(result.normalisedText()).isEqualTo(NORMALISED);
    }

    @Test
    void keepsACopyOfTheClaimedRestrictedNames() {
        var claimed = new ArrayList<>(List.of(new EvidenceRef("RN-0001", 0, 7)));
        var result = new ScreeningResult(Verdict.ALLOW, 1.0, List.of(), List.of(), VERSIONS, NORMALISED, claimed);
        claimed.clear();

        assertThat(result.claimedRestrictedNames()).containsExactly(new EvidenceRef("RN-0001", 0, 7));
        assertThatThrownBy(() -> result.claimedRestrictedNames().add(new EvidenceRef("RN-0002")))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void theShortConstructorClaimsNothing() {
        assertThat(allow(1.0).claimedRestrictedNames()).isEmpty();
    }

    @Test
    void toStringLeavesTheNormalisedTextOut() {
        assertThat(allow(1.0).toString()).doesNotContain("zzbrand").contains("16 code points");
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.0, Double.MIN_VALUE, 0.5, 0.9999999999999999, 1.0})
    void acceptsConfidenceInTheClosedUnitInterval(double confidence) {
        assertThat(allow(confidence).confidence()).isEqualTo(confidence);
    }

    @ParameterizedTest
    @ValueSource(
            doubles = {
                -Double.MIN_VALUE,
                1.0000000000000002,
                Double.NaN,
                Double.POSITIVE_INFINITY,
                Double.NEGATIVE_INFINITY
            })
    void rejectsConfidenceOutsideTheClosedUnitInterval(double confidence) {
        assertThatIllegalArgumentException().isThrownBy(() -> allow(confidence)).withMessageContaining("confidence");
    }

    @Test
    void negativeZeroConfidenceEqualsZero() {
        assertThat(allow(-0.0)).isEqualTo(allow(0.0));
    }

    @ParameterizedTest
    @EnumSource(
            value = Verdict.class,
            names = {"BLOCK", "REVIEW"})
    void blockAndReviewNeedAReason(Verdict verdict) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ScreeningResult(verdict, 0.9, List.of(SIGNAL), List.of(), VERSIONS, NORMALISED))
                .withMessageContaining(verdict.name())
                .withMessageContaining("reason code");
    }

    @ParameterizedTest
    @EnumSource(Verdict.class)
    void everyVerdictAcceptsAReason(Verdict verdict) {
        // ALLOW can carry one too, for example when it follows a past human decision.
        var result =
                new ScreeningResult(verdict, 0.9, List.of(), List.of(ReasonCode.PAST_DECISION), VERSIONS, NORMALISED);

        assertThat(result.reasonCodes()).containsExactly(ReasonCode.PAST_DECISION);
    }

    @Test
    void allowNeedsNoReason() {
        assertThat(allow(0.97).reasonCodes()).isEmpty();
    }

    @Test
    void listsAreCopiedAndUnmodifiable() {
        var signals = new ArrayList<>(List.of(SIGNAL));
        var reasons = new ArrayList<>(List.of(ReasonCode.LEXICON_SEVERE));
        var result = new ScreeningResult(Verdict.BLOCK, 1.0, signals, reasons, VERSIONS, NORMALISED);

        signals.clear();
        reasons.clear();

        assertThat(result.signals()).containsExactly(SIGNAL);
        assertThat(result.reasonCodes()).containsExactly(ReasonCode.LEXICON_SEVERE);
        assertThatThrownBy(() -> result.signals().add(SIGNAL)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> result.reasonCodes().add(ReasonCode.UNCERTAIN))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void reasonCodesComeOutOnceEachInRuleOrder() {
        var shuffled = List.of(
                ReasonCode.UNCERTAIN,
                ReasonCode.CATEGORY_THRESHOLD,
                ReasonCode.RESTRICTED_NAME,
                ReasonCode.CATEGORY_THRESHOLD,
                ReasonCode.UNCERTAIN);
        var result = new ScreeningResult(Verdict.BLOCK, 1.0, List.of(), shuffled, VERSIONS, NORMALISED);

        assertThat(result.reasonCodes())
                .containsExactly(ReasonCode.RESTRICTED_NAME, ReasonCode.CATEGORY_THRESHOLD, ReasonCode.UNCERTAIN);
    }

    @Test
    @SuppressWarnings("NullAway") // passes null on purpose to prove the constructor rejects it
    void rejectsEachNullComponentByName() {
        var signals = List.of(SIGNAL);
        var reasons = List.of(ReasonCode.LEXICON_SEVERE);
        assertThatNullPointerException()
                .isThrownBy(() -> new ScreeningResult(null, 1.0, signals, reasons, VERSIONS, NORMALISED))
                .withMessageContaining("verdict");
        assertThatNullPointerException()
                .isThrownBy(() -> new ScreeningResult(Verdict.BLOCK, 1.0, null, reasons, VERSIONS, NORMALISED))
                .withMessageContaining("signals");
        assertThatNullPointerException()
                .isThrownBy(() -> new ScreeningResult(Verdict.BLOCK, 1.0, signals, null, VERSIONS, NORMALISED))
                .withMessageContaining("reasonCodes");
        assertThatNullPointerException()
                .isThrownBy(() -> new ScreeningResult(Verdict.BLOCK, 1.0, signals, reasons, VERSIONS, null))
                .withMessageContaining("normalisedText");
        assertThatNullPointerException()
                .isThrownBy(() -> new ScreeningResult(Verdict.BLOCK, 1.0, signals, reasons, null, NORMALISED))
                .withMessageContaining("versions");
        assertThatNullPointerException()
                .isThrownBy(() -> new ScreeningResult(Verdict.BLOCK, 1.0, signals, reasons, VERSIONS, NORMALISED, null))
                .withMessageContaining("claimedRestrictedNames");
    }

    @Test
    @SuppressWarnings("NullAway") // passes null on purpose to prove the constructor rejects it
    void rejectsNullElements() {
        var signals = Arrays.asList(SIGNAL, null);
        var reasons = Arrays.asList(ReasonCode.LEXICON_SEVERE, null);
        assertThatNullPointerException()
                .isThrownBy(() -> new ScreeningResult(Verdict.ALLOW, 1.0, signals, List.of(), VERSIONS, NORMALISED));
        assertThatNullPointerException()
                .isThrownBy(() -> new ScreeningResult(Verdict.BLOCK, 1.0, List.of(), reasons, VERSIONS, NORMALISED));
    }
}
