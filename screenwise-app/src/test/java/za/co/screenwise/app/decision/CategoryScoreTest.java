package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.engine.EvidenceRef;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.SignalSource;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

class CategoryScoreTest {

    private static Signal signal(Category category, Severity severity, double score) {
        return new Signal(SignalSource.LEXICON, category, severity, score, new EvidenceRef("LEX-zz-0001"));
    }

    private static Signal hate(TargetGroup target, Severity severity, double score) {
        return new Signal(
                SignalSource.LEXICON,
                Category.HATE_SPEECH,
                Optional.of(target),
                severity,
                score,
                new EvidenceRef("LEX-zz-0002"));
    }

    private static CategoryScore nothing(Category category) {
        return new CategoryScore(category, null, 0.0, Severity.NONE);
    }

    @Test
    void noSignalsReportsEveryCategoryAtZeroInTaxonomyOrder() {
        assertThat(CategoryScore.from(List.of()))
                .containsExactlyElementsOf(Arrays.stream(Category.values())
                        .map(CategoryScoreTest::nothing)
                        .toList());
    }

    @Test
    void keepsTheHighestScoreAndSeverityPerCategoryAndTarget() {
        List<CategoryScore> scores = CategoryScore.from(List.of(
                signal(Category.PROFANITY, Severity.HIGH, 0.4),
                signal(Category.PROFANITY, Severity.LOW, 0.9),
                hate(TargetGroup.RELIGION, Severity.SEVERE, 1.0),
                hate(TargetGroup.RACE, Severity.MEDIUM, 0.5)));

        assertThat(scores.subList(0, 4))
                .containsExactly(
                        new CategoryScore(Category.PROFANITY, null, 0.9, Severity.HIGH),
                        new CategoryScore(Category.HATE_SPEECH, TargetGroup.RACE, 0.5, Severity.MEDIUM),
                        new CategoryScore(Category.HATE_SPEECH, TargetGroup.RELIGION, 1.0, Severity.SEVERE),
                        nothing(Category.INSULT));
    }

    @Test
    void aCategoryThatFiredHasOnlyItsOwnEntriesAndEveryOtherOneEntryAtZero() {
        List<CategoryScore> scores = CategoryScore.from(List.of(hate(TargetGroup.RACE, Severity.HIGH, 0.9)));

        assertThat(scores).hasSize(Category.values().length);
        assertThat(scores)
                .filteredOn(score -> score.category() == Category.HATE_SPEECH)
                .containsExactly(new CategoryScore(Category.HATE_SPEECH, TargetGroup.RACE, 0.9, Severity.HIGH));
        assertThat(scores)
                .filteredOn(score -> score.category() != Category.HATE_SPEECH)
                .containsExactlyElementsOf(Arrays.stream(Category.values())
                        .filter(category -> category != Category.HATE_SPEECH)
                        .map(CategoryScoreTest::nothing)
                        .toList());
    }

    @Test
    void aCategoryWithoutTargetComesBeforeTheSameCategoryWithOne() {
        Signal untargeted =
                new Signal(SignalSource.LEXICON, Category.INSULT, Severity.LOW, 0.2, new EvidenceRef("LEX-zz-0003"));
        Signal targeted = new Signal(
                SignalSource.LEXICON,
                Category.INSULT,
                Optional.of(TargetGroup.GENDER),
                Severity.LOW,
                0.3,
                new EvidenceRef("LEX-zz-0004"));

        assertThat(CategoryScore.from(List.of(targeted, untargeted)))
                .filteredOn(score -> score.category() == Category.INSULT)
                .extracting(CategoryScore::target)
                .containsExactly(null, TargetGroup.GENDER);
    }
}
