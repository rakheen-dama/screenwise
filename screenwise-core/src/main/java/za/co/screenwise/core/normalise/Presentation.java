package za.co.screenwise.core.normalise;

import com.ibm.icu.lang.UCharacter;
import com.ibm.icu.lang.UProperty;

/**
 * Code points that change how neighbouring text is displayed but say nothing themselves. They are
 * removed before anything else, so that a mark separated from its base by one of them still
 * composes: Unicode's default-ignorable code points (zero-width space and joiner, bidi marks, soft
 * hyphen, tags, variation selectors, Hangul fillers and the rest, from ICU's property data), the
 * format characters the property leaves out (interlinear annotation marks, Arabic number signs),
 * emoji skin-tone modifiers and the keycap enclosing mark. What is left of an emoji sequence is its
 * base code points.
 */
final class Presentation {

    private Presentation() {}

    static boolean isRemovable(int codePoint) {
        if (codePoint < 0x80) {
            return false;
        }
        return UCharacter.hasBinaryProperty(codePoint, UProperty.DEFAULT_IGNORABLE_CODE_POINT)
                || Character.getType(codePoint) == Character.FORMAT
                || (codePoint >= 0x1F3FB && codePoint <= 0x1F3FF)
                || codePoint == 0x20E3;
    }
}
