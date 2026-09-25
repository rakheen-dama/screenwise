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
    void allFirstThenAllSecondThenTheFirstTwoPositionsFlipped() {
        assertThat(readings("a1b1c1", 16)).containsExactly("aibici", "alblcl", "albici", "aiblci");
    }

    @Test
    void theLimitCutsTheReadingsInPriorityOrder() {
        assertThat(readings("a1b1", 3)).containsExactly("aibi", "albl", "albi");
        assertThat(readings("a1b1", 1)).containsExactly("aibi");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "no digit or symbol   | zzbadword society",
                "a year               | 2024",
                "numbers only         | 3 5 7",
                "digits next to punctuation only | 1-2",
                "digits with a space  | 20 24",
                "empty                | ''",
            })
    void theDigitOnlyRuleLeavesWordsMadeOfDigitsAlone(String description, String input) {
        assertThat(readings(input, 16)).as(description).isEmpty();
    }

    @Test
    void symbolSpellingsWithoutALetterStillFold() {
        assertThat(readings("$$$ @", 16)).containsExactly("sss a");
        assertThat(readings("4$$", 16)).containsExactly("ass");
    }

    @Test
    void everyWordGetsAllItsReadingsWhateverStandsBeforeIt() {
        // Two throwaway ambiguous positions ahead of the term must not use up the term's l reading.
        assertThat(readings("abc1 abc1 zzs1ur", 16)).contains("abcl abcl zzslur");
        assertThat(readings("zz|zz| zzs|ur", 16)).contains("zzlzzl zzslur");
        assertThat(readings("a1b1c1 d1", 16)).containsExactly("aibici di", "alblcl dl", "albici dl", "aiblci di");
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
