package za.co.screenwise.core.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.util.Arrays;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

class SignalTest {

    private static final EvidenceRef EVIDENCE = new EvidenceRef("LEX-zz-0001");

    private static Signal profanity(double score) {
        return new Signal(SignalSource.LEXICON, Category.PROFANITY, Severity.HIGH, score, EVIDENCE);
    }

    @Test
    void keepsEveryComponent() {
        var signal = new Signal(
                SignalSource.LEXICON_FUZZY,
                Category.HATE_SPEECH,
                Optional.of(TargetGroup.NATIONALITY),
                Severity.SEVERE,
                0.75,
                EVIDENCE);

        assertThat(signal.source()).isEqualTo(SignalSource.LEXICON_FUZZY);
        assertThat(signal.category()).isEqualTo(Category.HATE_SPEECH);
        assertThat(signal.targetGroup()).contains(TargetGroup.NATIONALITY);
        assertThat(signal.severity()).isEqualTo(Severity.SEVERE);
        assertThat(signal.score()).isEqualTo(0.75);
        assertThat(signal.evidence()).isEqualTo(EVIDENCE);
    }

    @Test
    void shortConstructorHasNoTargetGroup() {
        assertThat(profanity(0.5).targetGroup()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.0, Double.MIN_VALUE, 0.5, 0.9999999999999999, 1.0})
    void acceptsScoresInTheClosedUnitInterval(double score) {
        assertThat(profanity(score).score()).isEqualTo(score);
    }

    @ParameterizedTest
    @ValueSource(
            doubles = {
                -Double.MIN_VALUE,
                -1.0,
                1.0000000000000002,
                2.0,
                Double.NaN,
                Double.POSITIVE_INFINITY,
                Double.NEGATIVE_INFINITY
            })
    void rejectsScoresOutsideTheClosedUnitInterval(double score) {
        assertThatIllegalArgumentException().isThrownBy(() -> profanity(score)).withMessageContaining("score");
    }

    @Test
    void negativeZeroScoreEqualsZero() {
        // Record equality compares doubles bit-wise, so -0.0 would otherwise differ from 0.0.
        assertThat(profanity(-0.0)).isEqualTo(profanity(0.0));
    }

    @Test
    void hateSpeechWithoutATargetGroupIsRejected() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Signal(
                        SignalSource.LEXICON, Category.HATE_SPEECH, Severity.SEVERE, 1.0, EVIDENCE))
                .withMessageContaining("HATE_SPEECH")
                .withMessageContaining("target group");
    }

    @Test
    void hateSpeechWithATargetGroupIsAccepted() {
        for (TargetGroup group : TargetGroup.values()) {
            assertThat(new Signal(
                                    SignalSource.MODEL,
                                    Category.HATE_SPEECH,
                                    Optional.of(group),
                                    Severity.NONE,
                                    0.0,
                                    EVIDENCE)
                            .targetGroup())
                    .contains(group);
        }
    }

    @ParameterizedTest
    @EnumSource(value = Category.class, names = "HATE_SPEECH", mode = EnumSource.Mode.EXCLUDE)
    void otherCategoriesNeedNoTargetGroupButMayCarryOne(Category category) {
        assertThat(new Signal(SignalSource.LEXICON, category, Severity.LOW, 0.1, EVIDENCE).targetGroup())
                .isEmpty();
        assertThat(new Signal(
                                SignalSource.LEXICON,
                                category,
                                Optional.of(TargetGroup.GENDER),
                                Severity.LOW,
                                0.1,
                                EVIDENCE)
                        .targetGroup())
                .contains(TargetGroup.GENDER);
    }

    @Test
    void rejectsEachNullComponentByName() {
        var group = Optional.of(TargetGroup.RACE);
        assertThatNullPointerException()
                .isThrownBy(() -> new Signal(null, Category.PROFANITY, group, Severity.LOW, 0.1, EVIDENCE))
                .withMessageContaining("source");
        assertThatNullPointerException()
                .isThrownBy(() -> new Signal(SignalSource.LEXICON, null, group, Severity.LOW, 0.1, EVIDENCE))
                .withMessageContaining("category");
        assertThatNullPointerException()
                .isThrownBy(() -> new Signal(SignalSource.LEXICON, Category.PROFANITY, null, Severity.LOW, 0.1, EVIDENCE))
                .withMessageContaining("targetGroup");
        assertThatNullPointerException()
                .isThrownBy(() -> new Signal(SignalSource.LEXICON, Category.PROFANITY, group, null, 0.1, EVIDENCE))
                .withMessageContaining("severity");
        assertThatNullPointerException()
                .isThrownBy(() -> new Signal(SignalSource.LEXICON, Category.PROFANITY, group, Severity.LOW, 0.1, null))
                .withMessageContaining("evidence");
    }

    @Test
    void everySeverityIsAllowedIncludingNone() {
        // The API reports categories that were checked and scored low, with severity NONE (section 4).
        assertThat(Arrays.stream(Severity.values())
                        .map(s -> new Signal(SignalSource.MODEL, Category.INSULT, s, 0.02, EVIDENCE).severity()))
                .containsExactly(Severity.values());
    }
}
