package za.co.screenwise.core.normalise;

/**
 * Code points that change how neighbouring text is displayed but say nothing themselves. They are
 * removed before anything else, so that a mark separated from its base by one of them still
 * composes: format characters ({@code Cf}: zero-width space and joiner, bidi marks, soft hyphen,
 * tags), variation selectors, emoji skin-tone modifiers and the keycap enclosing mark. What is left
 * of an emoji sequence is its base code points.
 */
final class Presentation {

    private Presentation() {}

    static boolean isRemovable(int codePoint) {
        if (codePoint < 0x80) {
            return false;
        }
        return Character.getType(codePoint) == Character.FORMAT
                || (codePoint >= 0xFE00 && codePoint <= 0xFE0F)
                || (codePoint >= 0xE0100 && codePoint <= 0xE01EF)
                || (codePoint >= 0x1F3FB && codePoint <= 0x1F3FF)
                || codePoint == 0x20E3;
    }
}
