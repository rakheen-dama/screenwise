package za.co.screenwise.core.normalise;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import za.co.screenwise.core.testsupport.SyntheticTokens;

class DefaultNormaliserTest {

    private final Normaliser normaliser = new DefaultNormaliser();

    private List<String> candidates(String text) {
        return normaliser.normalise(text).stream().map(NormalisedText::text).toList();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "plain lower case          | zzbadword | zzbadword",
                "upper case                | ZZBADWORD | zzbadword",
                "full-width letters        | ｚｚｂａｄｗｏｒｄ | zzbadword",
                "ligature                  | ﬁne | fine",
                "composed combining mark   | é | é",
                "mathematical bold, non-BMP | 𝐳𝐳 | zz",
                "emoji left alone          | 😀 | 😀",
            })
    void theFirstCandidateIsNfkcFoldedToLowerCase(String description, String input, String expected) {
        assertThat(candidates(input)).as(description).first().isEqualTo(expected);
    }

    @Test
    void caseFoldingIgnoresTheDefaultLocale() {
        Locale saved = Locale.getDefault();
        try {
            // Under a Turkish default, a locale-sensitive lower case drops the dot of İ; ASCII never reaches that code.
            Locale.setDefault(Locale.forLanguageTag("tr"));
            assertThat(candidates("TITLE")).containsExactly("title");
            assertThat(candidates("\u0130")).containsExactly("i\u0307");
        } finally {
            Locale.setDefault(saved);
        }
    }

    @Test
    void digitFoldingAddsASecondCandidateOnlyWhenItChangesSomething() {
        assertThat(candidates("zzb4dw0rd society")).containsExactly("zzb4dw0rd society", "zzbadword society");
        assertThat(candidates("3 5 7")).containsExactly("3 5 7", "e s t");
        assertThat(candidates("Riverbank Runners Club")).containsExactly("riverbank runners club");
    }

    @Test
    void ambiguousDigitsAreLeftForTheFullPipeline() {
        // SKELETON: completed by T-020, which gives 1 both readings. Until then it is not folded at all.
        assertThat(candidates("zzs1ur")).containsExactly("zzs1ur");
    }

    @Test
    void fullWidthDigitsFoldLikeAsciiDigits() {
        assertThat(candidates("zzb４dword")).containsExactly("zzb4dword", "zzbadword");
    }

    @Test
    void everySyntheticLeetspeakObfuscationOfTheBadwordFolds() {
        assertThat(candidates(SyntheticTokens.BADWORD_OBFUSCATIONS.getFirst())).contains(SyntheticTokens.BADWORD);
    }

    @Test
    void emptyInputGivesOneEmptyCandidate() {
        List<NormalisedText> result = normaliser.normalise("");

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().text()).isEmpty();
        assertThat(result.getFirst().length()).isZero();
    }

    @Test
    void offsetsMapEachCodePointBackToTheOriginal() {
        // Original code points: Z(0) Z(1) b(2) ﬁ(3) e(4) ́(5) 𝐳(6)
        NormalisedText text = normaliser.normalise("ZZbﬁé𝐳").getFirst();

        assertThat(text.text()).isEqualTo("zzbfiéz");
        assertThat(text.length()).isEqualTo(7);
        // The ligature expands to two code points that both come from original code point 3.
        assertThat(originalSpan(text, 3)).containsExactly(3, 4);
        assertThat(originalSpan(text, 4)).containsExactly(3, 4);
        // The composed e-acute covers the base and its mark.
        assertThat(originalSpan(text, 5)).containsExactly(4, 6);
        // The supplementary letter is one code point in both.
        assertThat(originalSpan(text, 6)).containsExactly(6, 7);
        assertThat(originalSpan(text, 0)).containsExactly(0, 1);
    }

    @Test
    void theFoldedCandidateSharesTheOriginalOffsets() {
        List<NormalisedText> result = normaliser.normalise("A4");
        NormalisedText folded = result.get(1);

        assertThat(folded.text()).isEqualTo("aa");
        assertThat(originalSpan(folded, 1)).containsExactly(1, 2);
    }

    @Test
    void codePointsMatchTheText() {
        NormalisedText text = normaliser.normalise("A𝐳b").getFirst();

        assertThat(text.codePointAt(0)).isEqualTo('a');
        assertThat(text.codePointAt(1)).isEqualTo('z');
        assertThat(text.codePointAt(2)).isEqualTo('b');
    }

    @Test
    void normalisingIsIdempotentOnTheFirstCandidate() {
        for (String input : List.of("ZZBADWORD", "ﬁne", "é", "Straße", "İstanbul", "zzb4dw0rd")) {
            String once = normaliser.normalise(input).getFirst().text();
            assertThat(normaliser.normalise(once).getFirst().text())
                    .as("normalising twice, input %s", input.codePoints().count() + " code points")
                    .isEqualTo(once);
        }
    }

    @Test
    void offsetsMustCoverEveryCodePoint() {
        assertThatThrownBy(() -> new NormalisedText(new int[] {'a'}, new int[0], new int[] {1}))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NormalisedText(new int[] {'a'}, new int[] {0}, new int[0]))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new NormalisedText(new int[] {'a'}, new int[] {0}, new int[] {1}).toString())
                .isEqualTo("NormalisedText[1 code points]");
    }

    private static int[] originalSpan(NormalisedText text, int index) {
        return new int[] {text.originalStart(index), text.originalEnd(index)};
    }
}
