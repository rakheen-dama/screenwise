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
        Words.forEach(text, (start, end) -> words.add(span(text, start, end)));
        return words;
    }

    private static List<String> tokens(String input) {
        NormalisedText text = text(input);
        List<String> tokens = new ArrayList<>();
        Words.forEachToken(text, (start, end) -> tokens.add(span(text, start, end)));
        return tokens;
    }

    private static String span(NormalisedText text, int start, int end) {
        StringBuilder span = new StringBuilder();
        for (int i = start; i < end; i++) {
            span.appendCodePoint(text.codePointAt(i));
        }
        return span.toString();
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
    void apostrophesHyphensAndEmojiStayMatcherBoundaries() {
        // A term glued to a possessive, a hyphenated word or an emoji is still a whole word for the matchers.
        assertThat(Words.isWholeWord(text("zzbadword's club"), 0, 9)).isTrue();
        assertThat(Words.isWholeWord(text("zzbadword’s club"), 0, 9)).isTrue();
        assertThat(Words.isWholeWord(text("zzbadword-club"), 0, 9)).isTrue();
        assertThat(Words.isWholeWord(text("zzbadword🔥"), 0, 9)).isTrue();
        assertThat(Words.noWordsOutside(text("zzbrand 🔥"), 0, 7)).isTrue();
        assertThat(words("o'brien 🔥 zz-top")).containsExactly("o", "brien", "zz", "top");
    }

    @Test
    void onlyWordsOutsideASpanMeansTheSpanIsTheWholeText() {
        NormalisedText text = text("  zz brand ! ");

        assertThat(Words.noWordsOutside(text, 2, 10)).isTrue();
        assertThat(Words.noWordsOutside(text, 5, 10)).isFalse();
        assertThat(Words.noWordsOutside(text("zz brand x"), 0, 8)).isFalse();
    }

    @Test
    void tokensAreWordsJoinedByASingleApostropheOrHyphen() {
        assertThat(tokens("O'Brien St Mary’s Riverbank-Runners"))
                .containsExactly("o'brien", "st", "mary’s", "riverbank-runners");
        assertThat(tokens("rock'n'roll mary‐jane mary–jane")).containsExactly("rock'n'roll", "mary‐jane", "mary–jane");
    }

    @Test
    void aJoinerAtAnEdgeOrDoubledDoesNotJoin() {
        assertThat(tokens("'n klub")).containsExactly("n", "klub");
        assertThat(tokens("zz-- top zz'' top")).containsExactly("zz", "top", "zz", "top");
        assertThat(tokens("club- -club 'club'")).containsExactly("club", "club", "club");
        assertThat(tokens("zz-'top")).containsExactly("zz", "top");
    }

    @Test
    void digitsAndMarksArePartOfTokens() {
        assertThat(tokens("Class of 2024 covid19 4ever")).containsExactly("class", "of", "2024", "covid19", "4ever");
        assertThat(tokens("i̇k")).containsExactly("i̇k");
    }

    @Test
    void eachEmojiIsATokenOfItsOwnAndAFlagIsOne() {
        assertThat(tokens("Soweto🔥🔥 stokvel ❤")).containsExactly("soweto", "🔥", "🔥", "stokvel", "❤");
        assertThat(tokens("👍🏽 club")).containsExactly("👍", "club");
        assertThat(tokens("🇿🇦🇿🇦 🇿")).containsExactly("🇿🇦", "🇿🇦", "🇿");
        assertThat(tokens("zz-🔥")).containsExactly("zz", "🔥");
    }

    @Test
    void textWithoutTokensReportsNone() {
        assertThat(tokens("")).isEmpty();
        assertThat(tokens("!!! ... - '")).isEmpty();
    }

    @Test
    void joinersAreCanonicalisedForComparison() {
        assertThat(Words.canonicalJoiner('\'')).isEqualTo('\'');
        assertThat(Words.canonicalJoiner('’')).isEqualTo('\'');
        assertThat(Words.canonicalJoiner('-')).isEqualTo('-');
        assertThat(Words.canonicalJoiner('‐')).isEqualTo('-');
        assertThat(Words.canonicalJoiner('–')).isEqualTo('-');
        assertThat(Words.isJoiner('–')).isTrue();
        assertThat(Words.isJoiner('—')).isFalse();
        assertThat(Words.canonicalJoiner('a')).isEqualTo('a');
        assertThat(Words.isApostrophe('’')).isTrue();
        assertThat(Words.isApostrophe('-')).isFalse();
    }

    @Test
    void emojiTokensAreRecognised() {
        NormalisedText text = text("a🔥🇿🇦");

        assertThat(Words.isEmojiToken(text, 0)).isFalse();
        assertThat(Words.isEmojiToken(text, 1)).isTrue();
        assertThat(Words.isEmojiToken(text, 2)).isTrue();
    }

    @Test
    void aSingleTokenIsTheWholeTextAsOneToken() {
        assertThat(Words.isSingleToken(text("o'brien"))).isTrue();
        assertThat(Words.isSingleToken(text("Riverbank-Runners"))).isTrue();
        assertThat(Words.isSingleToken(text("2024"))).isTrue();
        assertThat(Words.isSingleToken(text("❤️"))).isTrue();
        assertThat(Words.isSingleToken(text("🇿🇦"))).isTrue();
        assertThat(Words.isSingleToken(text("st."))).isFalse();
        assertThat(Words.isSingleToken(text("'n"))).isFalse();
        assertThat(Words.isSingleToken(text("runners'"))).isFalse();
        assertThat(Words.isSingleToken(text("mary--jane"))).isFalse();
        assertThat(Words.isSingleToken(text("burial society"))).isFalse();
        assertThat(Words.isSingleToken(text("🔥🔥"))).isFalse();
        assertThat(Words.isSingleToken(text(""))).isFalse();
        assertThat(Words.isSingleToken(text("!"))).isFalse();
    }

    @Test
    void aSingleWordIsTheWholeTextAsOneWord() {
        assertThat(Words.isSingleWord(text("zzslurlongterm"))).isTrue();
        assertThat(Words.isSingleWord(text("zzbádword"))).isTrue();
        assertThat(Words.isSingleWord(text("2024"))).isTrue();
        // Joiners and emoji end a word, unlike a token.
        assertThat(Words.isSingleWord(text("o'brien"))).isFalse();
        assertThat(Words.isSingleWord(text("riverbank-runners"))).isFalse();
        assertThat(Words.isSingleWord(text("zzbadword🔥"))).isFalse();
        assertThat(Words.isSingleWord(text("burial society"))).isFalse();
        assertThat(Words.isSingleWord(text(""))).isFalse();
        assertThat(Words.isSingleWord(text("!"))).isFalse();
    }
}
