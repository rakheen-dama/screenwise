package za.co.screenwise.core.engine;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * One input to screen. The engine accepts any text, including empty text; length and presence
 * rules depend on the text type and are enforced at the API.
 *
 * <p>{@link #toString()} leaves the text out so that an accidental log line cannot leak it.
 *
 * @param text the text as the client sent it
 * @param textType what kind of text it is
 * @param localeHint the client's guess at the language; changes no signal in Phase 1 (design 5.2,
 *     "The locale hint"), never skips a check, and is never used for case conversion, which always
 *     uses {@link Locale#ROOT}
 * @param policyProfile the policy profile to decide with, never blank
 * @param verifiedOwnerClaims restricted-name ids the client claims verified ownership of; the policy
 *     honours a claim only where the profile permits it (docs/design/08-restricted-names.md,
 *     "Permitted use"). Copied. What a claim is and how a client sends one is the API's concern (T-033)
 */
public record ScreeningRequest(
        String text,
        TextType textType,
        Optional<Locale> localeHint,
        String policyProfile,
        Set<String> verifiedOwnerClaims) {

    /**
     * Validates the components.
     *
     * @throws NullPointerException if any component is null
     * @throws IllegalArgumentException if {@code policyProfile} or a claim is blank
     */
    public ScreeningRequest {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(textType, "textType");
        Objects.requireNonNull(localeHint, "localeHint");
        Checks.nonBlank(policyProfile, "policyProfile");
        verifiedOwnerClaims = Set.copyOf(Objects.requireNonNull(verifiedOwnerClaims, "verifiedOwnerClaims"));
        for (String claim : verifiedOwnerClaims) {
            if (claim.isBlank()) {
                throw new IllegalArgumentException("verifiedOwnerClaims must not contain a blank id");
            }
        }
    }

    /** A request without owner claims. */
    public ScreeningRequest(String text, TextType textType, Optional<Locale> localeHint, String policyProfile) {
        this(text, textType, localeHint, policyProfile, Set.of());
    }

    /** A request without a locale hint or owner claims. */
    public ScreeningRequest(String text, TextType textType, String policyProfile) {
        this(text, textType, Optional.empty(), policyProfile);
    }

    @Override
    public String toString() {
        return "ScreeningRequest[text=<" + text.codePointCount(0, text.length()) + " code points>, textType=" + textType
                + ", localeHint=" + localeHint + ", policyProfile=" + policyProfile + ", verifiedOwnerClaims="
                + verifiedOwnerClaims + "]";
    }
}
