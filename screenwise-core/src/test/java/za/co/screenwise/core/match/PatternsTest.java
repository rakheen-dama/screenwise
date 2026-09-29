package za.co.screenwise.core.match;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import za.co.screenwise.core.normalise.DefaultNormaliser;
import za.co.screenwise.core.normalise.Normaliser;

class PatternsTest {

    private static final Normaliser NORMALISER = new DefaultNormaliser();

    private static List<String> readings(String spelling) {
        return Patterns.readings(spelling, NORMALISER).stream()
                .map(codePoints -> new String(codePoints, 0, codePoints.length))
                .toList();
    }

    @Test
    void aSingleWordWithoutMarksHasOneReading() {
        assertThat(readings("ZZRoot")).containsExactly("zzroot");
    }

    @Test
    void theCuratedReadingComesFirstThenRunTogetherThenWithoutMarksThenBoth() {
        assertThat(readings("zzbád word")).containsExactly("zzbád word", "zzbádword", "zzbad word", "zzbadword");
    }

    @Test
    void aReadingThatRepeatsAnEarlierOneIsLeftOut() {
        assertThat(readings("zzrôot")).containsExactly("zzrôot", "zzroot");
        assertThat(readings("zzbad word")).containsExactly("zzbad word", "zzbadword");
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "zz-bad          | zzbad",
                "zz'bad          | zzbad",
                "zz & bad        | zzbad",
                "zz, bad. word!  | zzbadword",
            })
    void runningTogetherDropsSpacesAndPunctuation(String spelling, String runTogether) {
        assertThat(readings(spelling)).contains(runTogether);
    }

    @Test
    void aSpellingHoldingAnEmojiOrSymbolIsNeverRunTogether() {
        // Running it together would drop the emoji and widen the spelling to its words alone.
        assertThat(readings("zzbad 💩")).containsExactly("zzbad 💩");
        assertThat(readings("zzbád ©")).containsExactly("zzbád ©", "zzbad ©");
    }

    @Test
    void aSpellingWithoutWordsHasNoEmptyReading() {
        assertThat(readings("💩 💩")).containsExactly("💩 💩");
        assertThat(readings("-- !")).containsExactly("-- !");
    }
}
