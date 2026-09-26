package za.co.screenwise.app.decision;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The salted hash that replaces a decision's original text after retention: HMAC-SHA256 keyed by
 * the configured salt, written as {@code hmac-sha256:<64 hex digits>}. Keyed rather than a plain
 * digest because group names are short and guessable: without the key, nobody can confirm a guess.
 * The same text under the same key gives the same hash, so repeats stay countable. Thread-safe.
 */
final class TextHasher {

    static final String PREFIX = "hmac-sha256:";
    private static final String ALGORITHM = "HmacSHA256";

    private final SecretKeySpec key;

    TextHasher(String salt) {
        this.key = new SecretKeySpec(salt.getBytes(StandardCharsets.UTF_8), ALGORITHM);
    }

    String hash(String text) {
        try {
            // A Mac is not thread-safe; one per call is cheap next to the database round trip.
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            return PREFIX + HexFormat.of().formatHex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 is unavailable", e);
        }
    }

    @Override
    public String toString() {
        return "TextHasher[" + ALGORITHM + "]";
    }
}
