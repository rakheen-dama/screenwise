package za.co.screenwise.core.vocab;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.data.VocabularyKind;
import za.co.screenwise.core.normalise.DefaultNormaliser;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;

class VocabularyIndexTest {

    private static final Normaliser NORMALISER = new DefaultNormaliser();

    private static final VocabularyIndex INDEX = VocabularyIndex.build(
            List.of(
                    words("stokvel", "club", "runners", "st", "rock", "roll", "🙏", "🇿🇦"),
                    words("riverbank", "d’arcy-smith"),
                    new BenignVocabulary(
                            VocabularyKind.NAME,
                            List.of("en"),
                            "synthetic",
                            "n/a",
                            List.of("o'brien", "sipho", "mary")),
                    new BenignVocabulary(
                            VocabularyKind.PLACE,
                            List.of("en"),
                            "synthetic",
                            "n/a",
                            List.of("soweto", "mary", "ŝoŝo"))),
            NORMALISER);

    private static BenignVocabulary words(String... tokens) {
        return new BenignVocabulary(VocabularyKind.WORD, List.of("en"), "synthetic", "n/a", List.of(tokens));
    }

    private static Coverage coverage(String input) {
        return INDEX.coverage(NORMALISER.normalise(input).getFirst());
    }

    @Test
    void allKnownTokensGiveFullCoverageAcrossFiles() {
        assertThat(coverage("Riverbank Stokvel, CLUB")).isEqualTo(new Coverage(3, 3, 0));
        assertThat(coverage("Riverbank Stokvel, CLUB").ratio()).isEqualTo(1.0);
    }

    @Test
    void unknownTokensLowerCoverageAndReportTheirCountAndLongestLength() {
        assertThat(coverage("qwxv plonk")).isEqualTo(new Coverage(2, 0, 5));
        assertThat(coverage("qwxv plonk").ratio()).isEqualTo(0.0);
        assertThat(coverage("stokvel qwxv plonkers club")).isEqualTo(new Coverage(4, 2, 8));
        assertThat(coverage("stokvel qwxv plonkers club").ratio()).isEqualTo(0.5);
        assertThat(coverage("stokvel qwxv plonkers club").unknown()).isEqualTo(2);
    }

    @Test
    void textWithoutTokensHasNoCoverage() {
        assertThat(coverage("")).isEqualTo(new Coverage(0, 0, 0));
        assertThat(coverage("!!! ... - '").ratio()).isEqualTo(0.0);
    }

    @Test
    void aTokenListedWithAnApostropheOrHyphenIsKnownWhole() {
        assertThat(coverage("O'Brien club")).isEqualTo(new Coverage(2, 2, 0));
        assertThat(coverage("O’Brien")).isEqualTo(new Coverage(1, 1, 0));
        assertThat(coverage("D'Arcy‐Smith")).isEqualTo(new Coverage(1, 1, 0));
        assertThat(coverage("D’Arcy–Smith")).isEqualTo(new Coverage(1, 1, 0));
        // Listed whole only: its parts are not known on their own.
        assertThat(coverage("brien")).isEqualTo(new Coverage(1, 0, 5));
    }

    @Test
    void aJoinedTokenIsKnownWhenEveryPartIs() {
        assertThat(coverage("Riverbank-Runners Club")).isEqualTo(new Coverage(2, 2, 0));
        assertThat(coverage("rock'n'roll")).isEqualTo(new Coverage(1, 1, 0));
        assertThat(coverage("riverbank-qwxv")).isEqualTo(new Coverage(1, 0, 14));
    }

    @Test
    void aOneLetterPartNextToAnApostropheIsAClitic() {
        assertThat(coverage("Sipho's Stokvel")).isEqualTo(new Coverage(2, 2, 0));
        assertThat(coverage("St Mary’s")).isEqualTo(new Coverage(2, 2, 0));
        assertThat(coverage("o'soweto")).isEqualTo(new Coverage(1, 1, 0));
        // A clitic needs another part that counts, and a hyphen does not make one.
        assertThat(coverage("a'b")).isEqualTo(new Coverage(1, 0, 3));
        assertThat(coverage("s-club")).isEqualTo(new Coverage(1, 0, 6));
        assertThat(coverage("sipho's-qwxv")).isEqualTo(new Coverage(1, 0, 12));
    }

    @Test
    void digitsAreTokensLookedUpLikeAnyOther() {
        assertThat(coverage("Soweto Stokvel 2024")).isEqualTo(new Coverage(3, 2, 4));
        assertThat(coverage("88")).isEqualTo(new Coverage(1, 0, 2));
    }

    @Test
    void aListedEmojiIsKnownAndAnUnlistedOneIsNeutral() {
        assertThat(coverage("Soweto Stokvel 🙏")).isEqualTo(new Coverage(3, 3, 0));
        assertThat(coverage("🇿🇦 club")).isEqualTo(new Coverage(2, 2, 0));
        // Decoration neither helps nor hurts: an unlisted emoji or symbol is not counted at all.
        assertThat(coverage("★ Soweto Stokvel ★ 🔥🔥 ®")).isEqualTo(new Coverage(2, 2, 0));
        assertThat(coverage("qwxv 🔥")).isEqualTo(new Coverage(1, 0, 4));
        // So an input of unlisted emoji alone has no tokens, and no coverage.
        assertThat(coverage("🔥🔥")).isEqualTo(new Coverage(0, 0, 0));
    }

    @Test
    void marksAndLettersOutsideLatinOneAreCompared() {
        assertThat(coverage("Ŝoŝo")).isEqualTo(new Coverage(1, 1, 0));
        assertThat(coverage("ŝoŝa")).isEqualTo(new Coverage(1, 0, 4));
    }

    @Test
    void aTokenKeepsEveryKindItIsListedUnder() {
        assertThat(INDEX.kinds(primary("Mary"), 0, 4))
                .containsExactlyInAnyOrder(VocabularyKind.NAME, VocabularyKind.PLACE);
        assertThat(INDEX.kinds(primary("club"), 0, 4)).containsExactly(VocabularyKind.WORD);
        assertThat(INDEX.kinds(primary("qwxv"), 0, 4)).isEmpty();
        assertThat(INDEX.kinds(primary("big soweto"), 4, 10)).containsExactly(VocabularyKind.PLACE);
    }

    @Test
    void theIndexCountsDistinctTokens() {
        assertThat(INDEX.size()).isEqualTo(15);
    }

    @Test
    void anEmptyVocabularyKnowsNothing() {
        VocabularyIndex empty = VocabularyIndex.build(List.of(), NORMALISER);

        assertThat(empty.coverage(primary("stokvel club"))).isEqualTo(new Coverage(2, 0, 7));
        assertThat(empty.size()).isZero();
    }

    private static NormalisedText primary(String input) {
        return NORMALISER.normalise(input).getFirst();
    }
}
