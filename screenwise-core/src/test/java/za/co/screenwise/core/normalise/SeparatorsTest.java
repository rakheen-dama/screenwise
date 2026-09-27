package za.co.screenwise.core.normalise;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SeparatorsTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "hyphens inside a word          | zz-bad-word society | zzbadword society",
                "dots inside a word             | zz.bad.word | zzbadword",
                "underscores inside a word      | zz_bad_word | zzbadword",
                "a run of punctuation inside    | zz--bad | zzbad",
                "spaced-out letters             | z z b a d w o r d society | zzbadword society",
                "spaced-out pairs               | zz ba dw or d | zzbadword",
                "spaced-out letters with a leet symbol | z z b @ d | zzb@d",
                "initialism joins too           | a b stokvel | ab stokvel",
                "dashes between spaced letters  | z-z-s-l-u-r | zzslur",
                "punctuation and spaces         | z.z b.a.d | zz bad",
                "several spaces                 | z  z  b | zzb",
            })
    void joinedDeletesPunctuationInsideWordsAndJoinsShortWords(String description, String input, String expected) {
        NormalisedText joined = Separators.joined(CaseFold.ofRaw(input));

        assertThat(joined.text()).as(description).isEqualTo(expected);
        assertThat(joined.derivedBy(Step.SEPARATORS)).isTrue();
        assertThat(joined.derivedBy(Step.FLAT)).isFalse();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "ordinary words keep their spaces | zzbadword society",
                "one short word                   | zz society",
                "short words around a long one    | a society b",
                "punctuation between spaces       | zz - bad",
                "trailing punctuation             | zzbad!",
                "leading punctuation              | -zzbad",
                "empty                            | ''",
            })
    void joinedReturnsTheSameInstanceWhenNothingJoins(String description, String input) {
        NormalisedText text = CaseFold.ofRaw(input);

        assertThat(Separators.joined(text)).as(description).isSameAs(text);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "spaces                | zz brand | zzbrand",
                "spaced-out letters    | z z b a d w o r d | zzbadword",
                "punctuation and emoji | zz.bad 😀 word! | zzbadword",
                "leet symbols survive  | zz b@d | zzb@d",
            })
    void flatRemovesEverySeparator(String description, String input, String expected) {
        NormalisedText flat = Separators.flat(CaseFold.ofRaw(input));

        assertThat(flat.text()).as(description).isEqualTo(expected);
        assertThat(flat.derivedBy(Step.SEPARATORS)).isTrue();
        assertThat(flat.derivedBy(Step.FLAT)).isTrue();
    }

    @Test
    void flatReturnsTheSameInstanceWhenThereIsNoSeparatorOrNothingElse() {
        NormalisedText word = CaseFold.ofRaw("zzbadword");
        NormalisedText onlySeparators = CaseFold.ofRaw(" - ");

        assertThat(Separators.flat(word)).isSameAs(word);
        assertThat(Separators.flat(onlySeparators)).isSameAs(onlySeparators);
    }

    @Test
    void joinedCodePointsKeepTheirOwnSpans() {
        // z(0) space(1) z(2) space(3) b(4)
        NormalisedText joined = Separators.joined(CaseFold.ofRaw("z z b"));

        assertThat(joined.text()).isEqualTo("zzb");
        assertThat(joined.originalStart(1)).isEqualTo(2);
        assertThat(joined.originalStart(2)).isEqualTo(4);
        assertThat(joined.originalEnd(2)).isEqualTo(5);
    }
}
