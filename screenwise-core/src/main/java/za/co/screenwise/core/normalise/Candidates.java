package za.co.screenwise.core.normalise;

import java.util.Arrays;
import java.util.List;

/**
 * The bounded, ordered set of candidates of one input: the primary first, then derived candidates
 * in the order they were offered, each put into canonical form, without duplicates and never
 * empty, up to the cap.
 */
final class Candidates {

    private final NormalisedText[] items;
    private int size;

    Candidates(int cap, NormalisedText primary) {
        items = new NormalisedText[cap];
        items[0] = primary;
        size = 1;
    }

    /**
     * Offers {@code derived}; returns true when it was new and there was room. A step that changed
     * nothing hands back the candidate it was given, which is refused by identity before any work.
     */
    boolean add(NormalisedText derived) {
        if (size == items.length || derived.length() == 0) {
            return false;
        }
        if (isKnown(derived)) {
            return false;
        }
        // Canonical form rarely differs from the derived text, so the cheap check comes first and the fold after.
        NormalisedText canonical = CaseFold.canonical(derived);
        if (canonical != derived && isKnown(canonical)) {
            return false;
        }
        items[size++] = canonical;
        return true;
    }

    private boolean isKnown(NormalisedText candidate) {
        for (int i = 0; i < size; i++) {
            if (items[i] == candidate || items[i].text().equals(candidate.text())) {
                return true;
            }
        }
        return false;
    }

    boolean isFull() {
        return size == items.length;
    }

    int size() {
        return size;
    }

    NormalisedText get(int index) {
        return items[index];
    }

    List<NormalisedText> toList() {
        return List.of(Arrays.copyOf(items, size));
    }
}
