package za.co.screenwise.core.archfixture.stages.match;

import za.co.screenwise.core.engine.SignalSource;

/** A name matcher that reports fuzzy signals: breaks the deterministic-names rule on purpose. */
public final class RestrictedNameAsFuzzySignal {

    private RestrictedNameAsFuzzySignal() {}

    public static SignalSource source(boolean nearBenign) {
        return nearBenign ? SignalSource.LEXICON_FUZZY_BENIGN : SignalSource.LEXICON_FUZZY;
    }
}
