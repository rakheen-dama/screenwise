package za.co.screenwise.core.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** Pins the engine's enum names: they are stored in decisions and returned by the API. */
class EnumNamesTest {

    @Test
    void verdictNamesMatchSection4() {
        assertThat(Arrays.stream(Verdict.values()).map(Enum::name)).containsExactly("ALLOW", "BLOCK", "REVIEW");
    }

    @Test
    void reasonCodeNamesMatchSection10() {
        assertThat(Arrays.stream(ReasonCode.values()).map(Enum::name))
                .containsExactly(
                        "RESTRICTED_NAME",
                        "LEXICON_SEVERE",
                        "LEXICON_NEAR_MISS",
                        "PAST_DECISION",
                        "CATEGORY_THRESHOLD",
                        "UNCERTAIN");
    }

    @Test
    void signalSourceNamesMatchTheTier1Stages() {
        assertThat(Arrays.stream(SignalSource.values()).map(Enum::name))
                .containsExactly(
                        "RESTRICTED_NAME",
                        "LEXICON",
                        "LEXICON_FUZZY",
                        "LEXICON_FUZZY_BENIGN",
                        "MODEL",
                        "SIMILARITY",
                        "PAST_DECISION");
    }

    @Test
    void textTypeNamesMatchSection4() {
        assertThat(Arrays.stream(TextType.values()).map(Enum::name)).containsExactly("GROUP_NAME");
    }

    @Test
    void onlyTheTwoFuzzySourcesAreFuzzy() {
        assertThat(Arrays.stream(SignalSource.values()).filter(SignalSource::isFuzzy))
                .containsExactly(SignalSource.LEXICON_FUZZY, SignalSource.LEXICON_FUZZY_BENIGN);
    }
}
