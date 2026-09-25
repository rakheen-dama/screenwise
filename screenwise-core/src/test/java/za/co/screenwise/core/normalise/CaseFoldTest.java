package za.co.screenwise.core.normalise;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CaseFoldTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "plain                          | zzbadword | zzbadword",
                "upper case                     | ZZBADWORD | zzbadword",
                "full-width                     | ｚｚｂａｄｗｏｒｄ | zzbadword",
                "ligature                       | ﬁne | fine",
                "mathematical bold              | 𝐳𝐳 | zz",
                "Cyrillic a inside a Latin word | zzbаdword | zzbadword",
                "Cyrillic capital VE            | ZZВAD | zzbad",
                "Greek capital nu reads as N    | ΝΝ | nn",
                "Greek small nu reads as v      | νν | vv",
                "Greek capital sigma lowers to sigma, which reads as o | Σ | o",
                "zero-width space inside        | zzbad\u200Bword | zzbadword",
                "zero-width joiner inside       | zzbad\u200Dword | zzbadword",
                "soft hyphen inside             | zzbad\u00ADword | zzbadword",
                "mark after a removed joiner still composes | e\u200D́ | é",
                "variation selector dropped     | a\uFE0F | a",
                "skin tone dropped              | 👍\uD83C\uDFFD | 👍",
                "keycap reduces to its digit    | 1\uFE0F\u20E3 | 1",
                "composed Cyrillic io: base folds, mark stays | ё | ë",
                "Cyrillic a with acute recomposes on Latin a | а́ | á",
                "negative squared letters       | 🅱🅰🅳 | bad",
                "dotless i                      | ı | i",
                "Turkish capital dotted I       | İ | i̇",
                "emoji left alone               | 😀 | 😀",
                "Afrikaans marks kept           | Café | café",
            })
    void thePrimaryIsCanonical(String description, String input, String expected) {
        NormalisedText primary = CaseFold.ofRaw(input);

        assertThat(primary.text()).as(description).isEqualTo(expected);
        assertThat(CaseFold.ofRaw(primary.text()).text())
                .as("idempotent: %s", description)
                .isEqualTo(expected);
        assertThat(primary.isPrimary()).isTrue();
    }

    @Test
    void removedCharactersProduceNoCodePointAndJoinThePrecedingSpan() {
        // z(0) z(1) ZWSP(2) b(3)
        NormalisedText primary = CaseFold.ofRaw("zz\u200Bb");

        assertThat(primary.text()).isEqualTo("zzb");
        // The removed code point belongs to the sequence of the letter before it.
        assertThat(primary.originalStart(1)).isEqualTo(1);
        assertThat(primary.originalEnd(1)).isEqualTo(3);
        assertThat(primary.originalStart(2)).isEqualTo(3);
        assertThat(primary.originalEnd(2)).isEqualTo(4);
    }

    @Test
    void aMarkAfterARemovedJoinerSpansTheWholeSequence() {
        // e(0) ZWJ(1) acute(2) -> one composed code point covering all three
        NormalisedText primary = CaseFold.ofRaw("e\u200D́");

        assertThat(primary.length()).isEqualTo(1);
        assertThat(primary.originalStart(0)).isZero();
        assertThat(primary.originalEnd(0)).isEqualTo(3);
    }

    @Test
    void canonicalReturnsTheSameInstanceForCanonicalText() {
        NormalisedText ascii = CaseFold.ofRaw("zzbadword society");
        NormalisedText accented = CaseFold.ofRaw("café");

        assertThat(CaseFold.canonical(ascii)).isSameAs(ascii);
        assertThat(CaseFold.canonical(accented)).isSameAs(accented);
    }

    @Test
    void canonicalRecomposesADerivedCandidateAndKeepsItsSteps() {
        // A derived step left a Latin base and its mark apart: the canonical form composes them.
        NormalisedText apart =
                new NormalisedText(new int[] {'a', 0x0301}, new int[] {0, 1}, new int[] {1, 2}, Step.LEET.bit());

        NormalisedText canonical = CaseFold.canonical(apart);

        assertThat(canonical.text()).isEqualTo("á");
        assertThat(canonical.derivedBy(Step.LEET)).isTrue();
        assertThat(canonical.originalStart(0)).isZero();
        assertThat(canonical.originalEnd(0)).isEqualTo(2);
    }
}
