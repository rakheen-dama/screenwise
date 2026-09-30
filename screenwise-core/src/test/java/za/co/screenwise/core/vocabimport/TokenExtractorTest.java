package za.co.screenwise.core.vocabimport;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TokenExtractorTest {

    private static List<String> tokens(String text) {
        List<String> found = new ArrayList<>();
        TokenExtractor.tokens(text, found::add);
        return found;
    }

    @Test
    void splitsTextIntoTheTokensTheEngineReadsLowerCased() {
        assertThat(tokens("Riverbank Runners, (Stokvel) Club."))
                .containsExactly("riverbank", "runners", "stokvel", "club");
    }

    @Test
    void keepsWordsJoinedByOneApostropheOrHyphenAndWritesTheJoinerInAscii() {
        assertThat(tokens("O’Brien Riverbank‐Runners Mary–Jane"))
                .containsExactly("o'brien", "riverbank-runners", "mary-jane");
    }

    @Test
    void dropsJoinersAtAnEdgeOrDoubled() {
        assertThat(tokens("'n klub mary--jane runners-")).containsExactly("n", "klub", "mary", "jane", "runners");
    }

    @Test
    void dropsTokensWithDigitsBecauseNumbersAreNotBenignByDefault() {
        assertThat(tokens("Class of 2024 farm12 A1")).containsExactly("class", "of");
    }

    @Test
    void dropsEmojiAndFlags() {
        assertThat(tokens("Soweto 🔥 🇿🇦")).containsExactly("soweto");
    }

    @Test
    void keepsMarksAndComposesThem() {
        // e + combining acute composes to é, the form the validator compares after NFC.
        assertThat(tokens("Polokwane Tšhwane Ve\u0301nda")).containsExactly("polokwane", "tšhwane", "vénda");
    }

    @Test
    void dropsInvisibleCharactersInsideAWordRatherThanKeepingThemInTheToken() {
        assertThat(tokens("river\u200Bbank")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"İstanbul,i\u0307stanbul", "ÇAKIR,çakir", "STRASSE,strasse"})
    void lowerCasesWithTheRootLocale(String raw, String expected) {
        assertThat(tokens(raw)).containsExactly(expected);
    }

    @Test
    void readsNothingFromBlankOrSymbolOnlyText() {
        assertThat(tokens("")).isEmpty();
        assertThat(tokens(" ... --- ??? ")).isEmpty();
    }
}
