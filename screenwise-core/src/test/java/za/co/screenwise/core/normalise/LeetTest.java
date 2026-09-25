package za.co.screenwise.core.normalise;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LeetTest {

    private static List<String> readings(String input, int limit) {
        return Leet.readings(CaseFold.ofRaw(input), limit).stream()
                .map(NormalisedText::text)
                .toList();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "digits                 | zzb4dw0rd | zzbadword",
                "every unambiguous digit | z0z3z4z5z7z8z9 | zozezazsztzbzg",
                "symbols                | zzb@d $ociety | zzbad society",
                "plus reads as t        | b+ | bt",
                "only the word with a letter folds | zzb4d 2024 | zzbad 2024",
                "supplementary letters count as letters | 𐀀𐀀4 | 𐀀𐀀a",
            })
    void unambiguousCharactersGiveOneReading(String description, String input, String expected) {
        assertThat(readings(input, 16)).as(description).containsExactly(expected);
    }

    @Test
    void ambiguousCharactersGiveBothReadingsFirstReadingFirst() {
        assertThat(readings("zzs1ur", 16)).containsExactly("zzsiur", "zzslur");
        assertThat(readings("zz|ur", 16)).containsExactly("zziur", "zzlur");
    }

    @Test
    void twoAmbiguousPositionsVaryInBinaryOrderAndLaterOnesTakeTheFirstReading() {
        assertThat(readings("a1b1c1", 16)).containsExactly("aibici", "albici", "aiblci", "alblci");
    }

    @Test
    void theLimitCutsTheReadingsInPriorityOrder() {
        assertThat(readings("a1b1", 3)).containsExactly("aibi", "albi", "aibl");
        assertThat(readings("a1b1", 1)).containsExactly("aibi");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "no digit or symbol   | zzbadword society",
                "a year               | 2024",
                "numbers only         | 3 5 7",
                "symbols only         | $$$ @",
                "digit next to punctuation only | 1-2",
                "empty                | ''",
            })
    void theNumberOnlyRuleLeavesWordsWithoutALetterAlone(String description, String input) {
        assertThat(readings(input, 16)).as(description).isEmpty();
    }

    @Test
    void readingsShareTheOffsetsAndRecordTheStep() {
        NormalisedText primary = CaseFold.ofRaw("zzb4d");
        NormalisedText reading = Leet.readings(primary, 16).getFirst();

        assertThat(reading.originalStart(3)).isEqualTo(3);
        assertThat(reading.originalEnd(3)).isEqualTo(4);
        assertThat(reading.derivedBy(Step.LEET)).isTrue();
        assertThat(reading.derivedBy(Step.REPEATS)).isFalse();
    }
}
