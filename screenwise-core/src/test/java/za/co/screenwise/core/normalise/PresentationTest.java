package za.co.screenwise.core.normalise;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PresentationTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "zero-width space        | 200B | true",
                "zero-width joiner       | 200D | true",
                "zero-width non-joiner   | 200C | true",
                "left-to-right mark      | 200E | true",
                "right-to-left override  | 202E | true",
                "word joiner             | 2060 | true",
                "byte order mark         | FEFF | true",
                "soft hyphen             | 00AD | true",
                "Arabic letter mark      | 061C | true",
                "tag latin small letter g | E0067 | true",
                "variation selector 16   | FE0F | true",
                "variation selector 1    | FE00 | true",
                "variation selector 256  | E01EF | true",
                "skin tone light         | 1F3FB | true",
                "skin tone dark          | 1F3FF | true",
                "keycap enclosing mark   | 20E3 | true",
                "combining grapheme joiner | 034F | true",
                "Hangul choseong filler  | 115F | true",
                "Hangul jungseong filler | 1160 | true",
                "Hangul filler (compatibility) | 3164 | true",
                "halfwidth Hangul filler | FFA0 | true",
                "Khmer vowel inherent aq | 17B4 | true",
                "Mongolian free variation selector | 180B | true",
                "Mongolian vowel separator | 180E | true",
                "specials block          | FFF0 | true",
                "interlinear annotation anchor | FFF9 | true",
                "unassigned in the tags plane | E0FFF | true",
                "letter                  | 0061 | false",
                "digit                   | 0031 | false",
                "space                   | 0020 | false",
                "combining acute         | 0301 | false",
                "enclosing circle        | 20DD | false",
                "emoji base              | 1F44D | false",
                "regional indicator      | 1F1FF | false",
                "control (tab)           | 0009 | false",
                "supplementary letter    | 1D433 | false",
            })
    void removesFormatCharactersAndEmojiPresentationOnly(String description, String hex, boolean removable) {
        assertThat(Presentation.isRemovable(Integer.parseInt(hex, 16)))
                .as(description)
                .isEqualTo(removable);
    }
}
