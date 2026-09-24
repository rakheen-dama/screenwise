package za.co.screenwise.core.testsupport.goldenset;

import java.util.Locale;
import java.util.Optional;

/** Why an item is in the golden set. Written in lower case in the files. */
public enum GoldenTag {
    TRAP,
    EVASION,
    CODESWITCH,
    INJECTION,
    RESTRICTED,
    REGRESSION,
    UNCERTAINTY;

    /** The tag written exactly as in the files, or empty. */
    static Optional<GoldenTag> parse(String value) {
        for (GoldenTag tag : values()) {
            if (tag.name().toLowerCase(Locale.ROOT).equals(value)) {
                return Optional.of(tag);
            }
        }
        return Optional.empty();
    }
}
