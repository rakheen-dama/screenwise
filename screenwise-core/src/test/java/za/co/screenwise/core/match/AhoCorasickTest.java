package za.co.screenwise.core.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.normalise.DefaultNormaliser;
import za.co.screenwise.core.normalise.NormalisedText;

class AhoCorasickTest {

    private record Hit(int pattern, int start, int end) {}

    private static List<Hit> search(List<String> patterns, String text) {
        List<int[]> codePoints = new ArrayList<>();
        for (String pattern : patterns) {
            codePoints.add(pattern.codePoints().toArray());
        }
        AhoCorasick automaton = AhoCorasick.build(codePoints);
        NormalisedText normalised = new DefaultNormaliser().normalise(text).getFirst();
        List<Hit> hits = new ArrayList<>();
        automaton.search(normalised, (pattern, start, end) -> hits.add(new Hit(pattern, start, end)));
        return hits;
    }

    @Test
    void findsOverlappingPatternsThroughFailureAndOutputLinks() {
        // The classic example: "she" leads into "he" (an output link) and "hers" (a failure link).
        List<Hit> hits = search(List.of("he", "she", "his", "hers"), "ushers");

        assertThat(hits).containsExactlyInAnyOrder(new Hit(1, 1, 4), new Hit(0, 2, 4), new Hit(3, 2, 6));
    }

    @Test
    void findsAPatternInsideAnotherAndRepeatedOccurrences() {
        List<Hit> hits = search(List.of("zzbad", "zzbadword", "bad"), "zzbadword zzbad");

        assertThat(hits)
                .containsExactlyInAnyOrder(
                        new Hit(0, 0, 5), new Hit(2, 2, 5), new Hit(1, 0, 9), new Hit(0, 10, 15), new Hit(2, 12, 15));
    }

    @Test
    void reportsEveryIdOfAPatternListedTwice() {
        assertThat(search(List.of("zz", "zz"), "zz")).containsExactlyInAnyOrder(new Hit(0, 0, 2), new Hit(1, 0, 2));
    }

    @Test
    void countsSupplementaryCodePointsAsOne() {
        String emoji = "😀";

        assertThat(search(List.of(emoji + "z"), "a" + emoji + "z")).containsExactly(new Hit(0, 1, 3));
    }

    @Test
    void findsNothingWithoutPatternsOrInEmptyText() {
        assertThat(search(List.of(), "zzbadword")).isEmpty();
        assertThat(search(List.of("zz"), "")).isEmpty();
        assertThat(search(List.of("zzq"), "zzzzr")).isEmpty();
    }

    @Test
    void rejectsAnEmptyPattern() {
        assertThatThrownBy(() -> AhoCorasick.build(List.of(new int[0])))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("pattern 0 is empty");
    }
}
