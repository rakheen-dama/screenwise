package za.co.screenwise.core.normalise;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DiacriticsTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "Afrikaans circumflex and diaeresis | sê ën | se en",
                "Afrikaans acute                    | zzbádword | zzbadword",
                "Sepedi s caron                     | šoma | soma",
                "Tshivenda d with circumflex below  | ḓivha | divha",
                "Tshivenda t with circumflex below  | ṱama | tama",
                "Tshivenda l with circumflex below  | ḽala | lala",
                "Tshivenda n with dot above         | ṅala | nala",
                "Tshivenda n with circumflex below  | ṋala | nala",
                "a lone mark after a Latin letter   | zzbad́word | zzbadword",
                "an enclosing mark after a Latin letter | zzbad⃝word | zzbadword",
                "a spacing mark after a Latin letter | zzbadःword | zzbadword",
                "Turkish i with dot above           | i̇ | i",
            })
    void stripsLatinMarks(String description, String input, String expected) {
        assertThat(Diacritics.strip(CaseFold.ofRaw(input)).text())
                .as(description)
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "ASCII                        | zzbadword society",
                "letters without decomposition | ø đ æ ß",
                "Arabic letter with a vowel mark | بَ",
                "Devanagari with nukta        | क़",
                "emoji                        | 😀",
            })
    void leavesEverythingElseAsTheSameInstance(String description, String input) {
        NormalisedText text = CaseFold.ofRaw(input);

        assertThat(Diacritics.strip(text)).as(description).isSameAs(text);
    }

    @Test
    void theStrippedLetterKeepsTheSpanOfTheComposedOne() {
        // z(0) z(1) b(2) a(3) acute(4) d(5): composed á covers 3..5 and so does the stripped a
        NormalisedText stripped = Diacritics.strip(CaseFold.ofRaw("zzbád"));

        assertThat(stripped.text()).isEqualTo("zzbad");
        assertThat(stripped.originalStart(3)).isEqualTo(3);
        assertThat(stripped.originalEnd(3)).isEqualTo(5);
        assertThat(stripped.derivedBy(Step.DIACRITICS)).isTrue();
        assertThat(stripped.isPrimary()).isFalse();
    }
}
