package za.co.screenwise.app.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class RedactedTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void toStringCountsCodePointsAndNeverPrintsTheText() {
        // Two surrogate pairs and three ASCII letters: five code points, seven chars.
        Redacted text = Redacted.of("zz😀b😀");

        assertThat(text.toString()).isEqualTo("<redacted: 5 code points>").doesNotContain("zz");
    }

    @Test
    void revealReturnsTheTextUnchanged() {
        assertThat(Redacted.of("zzbadword society").reveal()).isEqualTo("zzbadword society");
    }

    @Test
    void recordsThatHoldItPrintOnlyTheCount() {
        record Holder(Redacted text) {}

        assertThat(new Holder(Redacted.of("zzbadword")).toString()).doesNotContain("zzbadword");
    }

    @Test
    void readsFromAJsonString() {
        record Body(Redacted text) {}

        Body body = json.readValue("{\"text\":\"zzmild club\"}", Body.class);

        assertThat(body.text().reveal()).isEqualTo("zzmild club");
    }

    @Test
    void refusesToBeWrittenAsJson() {
        // Nothing should turn screened text back into a response by accident.
        assertThatThrownBy(() -> json.writeValueAsString(Redacted.of("zzbadword")))
                .hasMessageNotContaining("zzbadword");
    }

    @Test
    void equalityFollowsTheText() {
        assertThat(Redacted.of("a")).isEqualTo(Redacted.of("a")).hasSameHashCodeAs(Redacted.of("a"));
        assertThat(Redacted.of("a")).isNotEqualTo(Redacted.of("b"));
    }
}
