package za.co.screenwise.core.normalise;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RepeatsTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "three                         | zzbaaadword | zzbadword",
                "many                          | zzbaaaaaaadword | zzbadword",
                "several runs                  | zzsluuurrr | zzslur",
                "double letters survive        | zzbaaadwoord | zzbadwoord",
                "a run of a supplementary letter | 𝐳𝐳𝐳a | 𝐳a",
                "digits never collapse         | zzz2000 | z2000",
            })
    void collapsesRunsOfThreeOrMoreLetters(String description, String input, String expected) {
        NormalisedText collapsed = Repeats.collapse(
                new NormalisedText(input.codePoints().toArray(), identity(input), identityEnds(input)));

        assertThat(collapsed.text()).as(description).isEqualTo(expected);
        assertThat(collapsed.derivedBy(Step.REPEATS)).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "no run          | zzbadword",
                "double letters  | zzbaadword",
                "digits          | 2000",
                "punctuation     | zz...bad",
                "empty           | ''",
            })
    void returnsTheSameInstanceWhenThereIsNoRun(String description, String input) {
        NormalisedText text = CaseFold.ofRaw(input);

        assertThat(Repeats.collapse(text)).as(description).isSameAs(text);
    }

    @Test
    void theCollapsedLetterSpansTheWholeRun() {
        // z(0) z(1) b(2) a(3) a(4) a(5) d(6)
        NormalisedText collapsed = Repeats.collapse(CaseFold.ofRaw("zzbaaad"));

        assertThat(collapsed.text()).isEqualTo("zzbad");
        assertThat(collapsed.originalStart(3)).isEqualTo(3);
        assertThat(collapsed.originalEnd(3)).isEqualTo(6);
        assertThat(collapsed.originalStart(4)).isEqualTo(6);
    }

    private static int[] identity(String text) {
        int count = text.codePointCount(0, text.length());
        int[] starts = new int[count];
        for (int i = 0; i < count; i++) {
            starts[i] = i;
        }
        return starts;
    }

    private static int[] identityEnds(String text) {
        int[] ends = identity(text);
        for (int i = 0; i < ends.length; i++) {
            ends[i]++;
        }
        return ends;
    }
}
