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
                "Cyrillic palochka           | 04C0 | I",
                "Cyrillic small palochka     | 04CF | l",
                "Greek small alpha           | 03B1 | a",
                "Greek small omicron         | 03BF | o",
                "Greek small nu              | 03BD | v",
                "Greek capital nu            | 039D | N",
                "Greek capital iota          | 0399 | I",
                "Greek capital rho           | 03A1 | P",
                "Latin dotless i             | 0131 | i",
                "Latin dotless j             | 0237 | j",
                "Latin script g              | 0261 | g",
                "negative squared A          | 1F170 | a",
                "negative squared Z          | 1F189 | z",
            })
    void foldsLookAlikesToTheAsciiLetter(String description, String hex, String letter) {
        assertThat(Confusables.fold(Integer.parseInt(hex, 16))).as(description).isEqualTo(letter.codePointAt(0));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "ASCII letter          | 0061",
                "ASCII digit           | 0031",
                "vertical bar          | 007C",
                "e acute               | 00E9",
                "Cyrillic small ve     | 0432",
                "Cyrillic small zhe    | 0436",
                "Greek small beta      | 03B2",
                "regional indicator Z  | 1F1FF",
                "squared A (NFKC folds it) | 1F130",
                "emoji                 | 1F44D",
            })
    void leavesEverythingElseAlone(String description, String hex) {
        int codePoint = Integer.parseInt(hex, 16);
        assertThat(Confusables.fold(codePoint)).as(description).isEqualTo(codePoint);
    }

    @Test
    void theTableIsSortedWithNonAsciiSourcesAndAsciiLetterTargets() {
        assertThat(Confusables.SOURCES).hasSameSizeAs(Confusables.TARGETS);
        assertThat(Confusables.SOURCES).hasSizeGreaterThan(70);
        for (int i = 0; i < Confusables.SOURCES.length; i++) {
            int source = Confusables.SOURCES[i];
            int target = Confusables.TARGETS[i];
            assertThat(source).as("source %d", i).isGreaterThanOrEqualTo(0x80);
            assertThat(target)
                    .as("target of U+%04X", source)
                    .matches(t -> (t >= 'a' && t <= 'z') || (t >= 'A' && t <= 'Z'));
            if (i > 0) {
                assertThat(source).as("sorted at %d", i).isGreaterThan(Confusables.SOURCES[i - 1]);
            }
        }
    }
}
