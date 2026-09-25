package za.co.screenwise.core.normalise;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class WordsTest {

    private static NormalisedText text(String input) {
        return new DefaultNormaliser().normalise(input).getFirst();
    }

    private static List<String> words(String input) {
        NormalisedText text = text(input);
        List<String> words = new ArrayList<>();
        Words.forEach(text, (start, end) -> words.add(text.text().substring(start, end)));
        return words;
    }

    @Test
    void wordsAreRunsOfLettersDigitsAndMarks() {
        assertThat(words("  Riverbank-Runners, club 2024!  ")).containsExactly("riverbank", "runners", "club", "2024");
        assertThat(words("i̇k")).containsExactly("i̇k");
        assertThat(words("")).isEmpty();
        assertThat(words("!!! ...")).isEmpty();
    }

    @Test
    void wholeWordNeedsANonWordCodePointOrAnEdgeOnBothSides() {
        NormalisedText text = text("zzbadword zzbadwordville");

        assertThat(Words.isWholeWord(text, 0, 9)).isTrue();
        assertThat(Words.isWholeWord(text, 10, 19)).isFalse();
        assertThat(Words.isWholeWord(text, 1, 9)).isFalse();
        assertThat(Words.isWholeWord(text("a zz"), 2, 4)).isTrue();
    }

    @Test
    void onlyWordsOutsideASpanMeansTheSpanIsTheWholeText() {
        NormalisedText text = text("  zz brand ! ");

        assertThat(Words.noWordsOutside(text, 2, 10)).isTrue();
        assertThat(Words.noWordsOutside(text, 5, 10)).isFalse();
        assertThat(Words.noWordsOutside(text("zz brand x"), 0, 8)).isFalse();
    }
}
