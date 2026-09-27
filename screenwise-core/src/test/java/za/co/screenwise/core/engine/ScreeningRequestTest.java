package za.co.screenwise.core.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ScreeningRequestTest {

    @Test
    void keepsEveryComponent() {
        var zulu = Locale.forLanguageTag("zu-ZA");
        var request = new ScreeningRequest("zzbadword club", TextType.GROUP_NAME, Optional.of(zulu), "default");

        assertThat(request.text()).isEqualTo("zzbadword club");
        assertThat(request.textType()).isEqualTo(TextType.GROUP_NAME);
        assertThat(request.localeHint()).contains(zulu);
        assertThat(request.policyProfile()).isEqualTo("default");
    }

    @Test
    void keepsACopyOfTheVerifiedOwnerClaims() {
        Set<String> claims = new HashSet<>(Set.of("RN-0001"));
        var request = new ScreeningRequest("club", TextType.GROUP_NAME, Optional.empty(), "default", claims);
        claims.add("RN-0002");

        assertThat(request.verifiedOwnerClaims()).containsExactly("RN-0001");
        assertThatThrownBy(() -> request.verifiedOwnerClaims().add("RN-0003"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void shorterConstructorsClaimNothing() {
        assertThat(new ScreeningRequest("club", TextType.GROUP_NAME, "default").verifiedOwnerClaims())
                .isEmpty();
        assertThat(new ScreeningRequest("club", TextType.GROUP_NAME, Optional.empty(), "default").verifiedOwnerClaims())
                .isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void rejectsABlankClaim(String claim) {
        assertThatIllegalArgumentException()
                .isThrownBy(() ->
                        new ScreeningRequest("club", TextType.GROUP_NAME, Optional.empty(), "default", Set.of(claim)))
                .withMessageContaining("verifiedOwnerClaims");
    }

    @Test
    void shortConstructorHasNoLocaleHint() {
        assertThat(new ScreeningRequest("club", TextType.GROUP_NAME, "default").localeHint())
                .isEmpty();
    }

    @Test
    void acceptsEmptyText() {
        // Length rules depend on the text type and are enforced at the API; the engine must cope with anything.
        assertThat(new ScreeningRequest("", TextType.GROUP_NAME, "default").text())
                .isEmpty();
    }

    @Test
    @SuppressWarnings("NullAway") // passes null on purpose to prove the constructor rejects it
    void rejectsEachNullComponentByName() {
        assertThatNullPointerException()
                .isThrownBy(() -> new ScreeningRequest(null, TextType.GROUP_NAME, Optional.empty(), "default"))
                .withMessageContaining("text");
        assertThatNullPointerException()
                .isThrownBy(() -> new ScreeningRequest("club", null, Optional.empty(), "default"))
                .withMessageContaining("textType");
        assertThatNullPointerException()
                .isThrownBy(() -> new ScreeningRequest("club", TextType.GROUP_NAME, null, "default"))
                .withMessageContaining("localeHint");
        assertThatNullPointerException()
                .isThrownBy(() -> new ScreeningRequest("club", TextType.GROUP_NAME, Optional.empty(), null))
                .withMessageContaining("policyProfile");
        assertThatNullPointerException()
                .isThrownBy(() -> new ScreeningRequest("club", TextType.GROUP_NAME, Optional.empty(), "default", null))
                .withMessageContaining("verifiedOwnerClaims");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t"})
    void rejectsBlankProfileName(String policyProfile) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ScreeningRequest("club", TextType.GROUP_NAME, policyProfile))
                .withMessageContaining("policyProfile");
    }

    @Test
    void toStringOfEmptyTextCountsZero() {
        assertThat(new ScreeningRequest("", TextType.GROUP_NAME, "default").toString())
                .contains("<0 code points>");
    }

    @Test
    void toStringCountsCombiningAndZeroWidthMarksAsCodePoints() {
        // "e" + combining acute (U+0301) + zero-width space (U+200B) + "x": four code points.
        var request = new ScreeningRequest("e\u0301\u200Bx", TextType.GROUP_NAME, "default");

        assertThat(request.toString()).contains("<4 code points>");
    }

    @Test
    void toStringNeverContainsTheText() {
        var request = new ScreeningRequest("zzslur 😀 club", TextType.GROUP_NAME, "strict");

        assertThat(request.toString())
                .doesNotContain("zzslur")
                .contains("GROUP_NAME")
                .contains("strict")
                // Code points, not chars: the emoji is one surrogate pair.
                .contains("13 code points");
    }
}
