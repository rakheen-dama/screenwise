package za.co.screenwise.core.normalise;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ConfusablesTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "Cyrillic small a            | 0430 | a",
                "Cyrillic capital A          | 0410 | A",
                "Cyrillic small ie           | 0435 | e",
                "Cyrillic small o            | 043E | o",
                "Cyrillic small er           | 0440 | p",
                "Cyrillic small es           | 0441 | c",
                "Cyrillic capital ve         | 0412 | B",
                "Cyrillic capital en         | 041D | H",
                "Ukrainian capital I         | 0406 | I",
                "Cyrillic capital palochka   | 04C0 | I",
                "Greek capital iota          | 0399 | I",
                "Ahom letter ka reads as m, not rn | 11700 | m",
                "mathematical bold capital A (supplementary path) | 1D400 | A",
                "Cyrillic small palochka     | 04CF | i",
                "Greek small alpha           | 03B1 | a",
                "Greek small omicron         | 03BF | o",
                "Greek small nu              | 03BD | v",
                "Greek capital nu            | 039D | N",
                "Greek capital rho           | 03A1 | P",
                "Greek small sigma           | 03C3 | o",
                "Armenian small oh           | 0585 | o",
                "Armenian small ayb          | 0561 | w",
                "Cherokee letter A           | 13AA | A",
                "Latin small capital O       | 1D0F | o",
                "IPA alpha                   | 0251 | a",
                "Latin dotless i             | 0131 | i",
                "Latin script g              | 0261 | g",
                "Latin small ligature oe     | 0153 | oe",
                "negative squared A          | 1F170 | a",
                "negative squared Z          | 1F189 | z",
            })
    void aLetterWhoseSkeletonIsAsciiLettersFoldsToThem(String description, String hex, String letters) {
        assertThat(Confusables.asciiLetters(Integer.parseInt(hex, 16)))
                .as(description)
                .isEqualTo(letters);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "ASCII letter                 | 0061",
                "ASCII digit 1 (skeleton l)   | 0031",
                "ASCII capital I (skeleton l) | 0049",
                "vertical bar                 | 007C",
                "s caron: skeleton rewrites the mark | 0161",
                "l with stroke                | 0142",
                "capital I with dot above     | 0130",
                "e acute                      | 00E9",
                "Cyrillic small ve: skeleton is a small capital | 0432",
                "Cyrillic small zhe           | 0436",
                "Greek small beta             | 03B2",
                "Greek small final sigma      | 03C2",
                "Cherokee small letter a: skeleton is a small capital | AB7A",
                "regional indicator Z         | 1F1FF",
                "squared A (NFKD folds it)    | 1F130",
                "emoji                        | 1F44D",
                "CJK                          | 4E2D",
                "Arabic letter                | 0628",
                "Devanagari digit             | 0967",
                "combining acute              | 0301",
            })
    void everythingElseIsLeftAlone(String description, String hex) {
        assertThat(Confusables.asciiLetters(Integer.parseInt(hex, 16)))
                .as(description)
                .isNull();
    }

    @Test
    void aCaselessStrokeThatReadsAsLGivesTheAmbiguousBar() {
        // Khoisan click, runic isa, Tifinagh yi, Hebrew vav: the leet step then reads | as i or l.
        for (int codePoint : new int[] {0x01C0, 0x16C1, 0x2D4F, 0x05D5}) {
            assertThat(Confusables.asciiLetters(codePoint))
                    .as("U+%04X", codePoint)
                    .isEqualTo("|");
        }
    }

    @Test
    void foldReplacesEveryLookAlikeAndKeepsTheRest() {
        assertThat(Confusables.fold("zzbаdwоrd", false)).isEqualTo("zzbadword");
        assertThat(Confusables.fold("ВАD", false)).isEqualTo("BAD");
        assertThat(Confusables.fold("ВАd", true)).isEqualTo("bad");
        assertThat(Confusables.fold("œuvre", false)).isEqualTo("oeuvre");
    }

    @Test
    void foldReturnsTheSameInstanceWhenNothingFolds() {
        String plain = "zzbadword society šé 中";

        assertThat(Confusables.fold(plain, false)).isSameAs(plain);
        assertThat(Confusables.fold("", true)).isEmpty();
    }
}
