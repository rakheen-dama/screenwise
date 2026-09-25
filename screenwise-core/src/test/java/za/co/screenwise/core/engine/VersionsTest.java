package za.co.screenwise.core.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class VersionsTest {

    @Test
    void keepsEveryComponent() {
        var versions = new Versions(412, "ngram-2026.09.1", 17);

        assertThat(versions.lexicon()).isEqualTo(412);
        assertThat(versions.model()).isEqualTo("ngram-2026.09.1");
        assertThat(versions.policy()).isEqualTo(17);
    }

    @Test
    void acceptsTheFirstVersion() {
        var versions = new Versions(1, "none", 1);

        assertThat(versions.lexicon()).isEqualTo(1);
        assertThat(versions.model()).isEqualTo("none");
        assertThat(versions.policy()).isEqualTo(1);
    }

    @Test
    void acceptsTheLargestVersion() {
        var versions = new Versions(Long.MAX_VALUE, "none", Long.MAX_VALUE);

        assertThat(versions.lexicon()).isEqualTo(Long.MAX_VALUE);
        assertThat(versions.policy()).isEqualTo(Long.MAX_VALUE);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1, Long.MIN_VALUE})
    void rejectsLexiconVersionBelowOne(long lexicon) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Versions(lexicon, "none", 1))
                .withMessageContaining("lexicon");
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1, Long.MIN_VALUE})
    void rejectsPolicyVersionBelowOne(long policy) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Versions(1, "none", policy))
                .withMessageContaining("policy");
    }

    @Test
    @SuppressWarnings("NullAway") // passes null on purpose to prove the constructor rejects it
    void rejectsNullModel() {
        assertThatNullPointerException()
                .isThrownBy(() -> new Versions(1, null, 1))
                .withMessageContaining("model");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void rejectsBlankModel(String model) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Versions(1, model, 1))
                .withMessageContaining("model");
    }
}
