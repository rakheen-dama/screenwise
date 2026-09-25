package za.co.screenwise.core.normalise;

/**
 * Code points that change how neighbouring text is displayed but say nothing themselves. They are
 * removed before anything else, so that a mark separated from its base by one of them still
 * composes: format characters ({@code Cf}: zero-width space and joiner, bidi marks, soft hyphen,
 * tags), the other default-ignorable code points (the combining grapheme joiner, Hangul fillers,
 * Khmer and Mongolian vowel and variation selectors, variation selectors, the specials block),
 * emoji skin-tone modifiers and the keycap enclosing mark. What is left of an emoji sequence is its
 * base code points.
 */
final class Presentation {

    private Presentation() {}

    static boolean isRemovable(int codePoint) {
        if (codePoint < 0x80) {
            return false;
        }
        if (Character.getType(codePoint) == Character.FORMAT) {
            return true;
        }
        return switch (codePoint) {
            // U+2065 is unassigned but default-ignorable: listed so an assignment later changes nothing here.
            case 0x034F, 0x115F, 0x1160, 0x17B4, 0x17B5, 0x2065, 0x20E3, 0x3164, 0xFFA0 -> true;
            default ->
                (codePoint >= 0x180B && codePoint <= 0x180F)
                        || (codePoint >= 0xFE00 && codePoint <= 0xFE0F)
                        || (codePoint >= 0xFFF0 && codePoint <= 0xFFF8)
                        || (codePoint >= 0x1F3FB && codePoint <= 0x1F3FF)
                        || (codePoint >= 0xE0000 && codePoint <= 0xE0FFF);
        };
    }
}
