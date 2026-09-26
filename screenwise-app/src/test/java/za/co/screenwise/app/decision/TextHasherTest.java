package za.co.screenwise.app.decision;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextHasherTest {

    private static final String SALT = "a-salt-of-at-least-thirty-two-characters";

    @Test
    void theHashIsHmacSha256OfTheTextKeyedByTheSaltInHex() {
        // Computed independently: printf %s 'Riverbank Runners Club' | openssl dgst -sha256 -hmac '<SALT>'
        assertThat(new TextHasher(SALT).hash("Riverbank Runners Club"))
                .isEqualTo("hmac-sha256:" + "01eeb11900ae58fb8666bf35a506e0094db4d7cc20e2f2aa83168ba0059ec318");
    }

    @Test
    void theSameTextGivesTheSameHashAndTheSaltChangesIt() {
        TextHasher hasher = new TextHasher(SALT);

        assertThat(hasher.hash("Riverbank Runners Club")).isEqualTo(hasher.hash("Riverbank Runners Club"));
        assertThat(new TextHasher(SALT + "x").hash("Riverbank Runners Club"))
                .isNotEqualTo(hasher.hash("Riverbank Runners Club"));
    }

    @Test
    void theHashFitsWhereTheTextWasAndCarriesNoneOfIt() {
        String hash = new TextHasher(SALT).hash("Riverbank Runners Club");

        assertThat(hash).matches("hmac-sha256:[0-9a-f]{64}").doesNotContain("Riverbank");
    }

    @Test
    void theHasherNeverPrintsItsSalt() {
        assertThat(new TextHasher(SALT).toString()).doesNotContain(SALT);
    }
}
