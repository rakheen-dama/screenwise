package za.co.screenwise.core.data;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LanguageTagTest {

    @ParameterizedTest
    @ValueSource(strings = {"zu", "nso", "en-ZA", "hi-ZA", "tsotsitaal", "fanagalo"})
    void acceptsCodesRegionsAndNamedVarieties(String tag) {
        assertThat(LanguageTag.isPrintable(tag)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "e", "english", "EN", "en-za", "en_ZA", "zzbadword", "en-ZA-x", "zu "})
    void refusesEverythingElse(String tag) {
        assertThat(LanguageTag.isPrintable(tag)).isFalse();
    }

    @Test
    void namesTheUniversalValue() {
        assertThat(LanguageTag.ALL).isEqualTo("all");
        assertThat(LanguageTag.isPrintable(LanguageTag.ALL)).isTrue();
    }
}
