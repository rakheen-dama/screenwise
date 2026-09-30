package za.co.screenwise.core.vocabimport;

import java.util.List;

/** Language tags the importers write, as the lexicon spells them. */
final class Languages {

    /** The eleven official languages (South African Sign Language has no written vocabulary). */
    static final List<String> OFFICIAL = List.of("en", "af", "zu", "xh", "nso", "st", "tn", "ts", "ve", "ss", "nr");

    private Languages() {}
}
