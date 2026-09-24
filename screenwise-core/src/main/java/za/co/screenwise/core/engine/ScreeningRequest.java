package za.co.screenwise.core.engine;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * One input to screen. The engine accepts any text, including empty text; length and presence
 * rules depend on the text type and are enforced at the API.
 *
 * <p>{@link #toString()} leaves the text out so that an accidental log line cannot leak it.
 *
 * @param text the text as the client sent it
 * @param textType what kind of text it is
 * @param localeHint the client's guess at the language; adjusts weights, never skips a check
 * @param profileName the policy profile to decide with, never blank
 * @throws NullPointerException if any component is null
 * @throws IllegalArgumentException if {@code profileName} is blank
 */
public record ScreeningRequest(String text, TextType textType, Optional<Locale> localeHint, String profileName) {

    public ScreeningRequest {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(textType, "textType");
        Objects.requireNonNull(localeHint, "localeHint");
        Checks.nonBlank(profileName, "profileName");
    }

    /** A request without a locale hint. */
    public ScreeningRequest(String text, TextType textType, String profileName) {
        this(text, textType, Optional.empty(), profileName);
    }

    @Override
    public String toString() {
        return "ScreeningRequest[text=<" + text.codePointCount(0, text.length()) + " code points>, textType="
                + textType + ", localeHint=" + localeHint + ", profileName=" + profileName + "]";
    }
}
