package za.co.screenwise.core.testsupport.goldenset;

import java.util.Locale;
import java.util.Optional;

/**
 * Why an item is in the golden set. Written in lower case in the files, with a hyphen for each
 * underscore ({@code codeswitch-en}).
 */
public enum GoldenTag {
    TRAP,
    EVASION,
    CODESWITCH,
    INJECTION,
    RESTRICTED,
    REGRESSION,
    UNCERTAINTY,
    AGGLUTINATION,
    CODESWITCH_AF,
    CODESWITCH_EN,
    CONTEXT,
    KAAPS,
    MILD,
    POLITICAL,
    SCAM,
    SLANG,
    SPACING,
    TARGETED,
    UNICODE;

    /** The tag as the files write it. */
    String written() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    /** The tag written exactly as in the files, or empty. */
    static Optional<GoldenTag> parse(String value) {
        for (GoldenTag tag : values()) {
            if (tag.written().equals(value)) {
                return Optional.of(tag);
            }
        }
        return Optional.empty();
    }
}
