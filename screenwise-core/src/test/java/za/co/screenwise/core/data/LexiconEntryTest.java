package za.co.screenwise.core.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;

class LexiconEntryTest {

    private static LexiconEntry withLanguages(List<String> languages) {
        return new LexiconEntry(
                "LEX-zz-0001",
                "zzbadword",
                List.of(),
                languages,
                Category.PROFANITY,
                Optional.empty(),
                Severity.HIGH,
                MatchMode.WHOLE_WORD,
                0,
                List.of(),
                EntryStatus.ACTIVE,
                "synthetic fixture",
                "");
    }

    @Test
    void anEntryWhoseOnlyLanguageIsAllIsUniversal() {
        assertThat(withLanguages(List.of(LanguageTag.ALL)).isUniversal()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "en|all", "all|en", "tsotsitaal", "ALL"})
    void anyOtherLanguageListIsNot(String languages) {
        assertThat(withLanguages(List.of(languages.split("\\|"))).isUniversal()).isFalse();
    }
}
