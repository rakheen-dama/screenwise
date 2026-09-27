package za.co.screenwise.core.archfixture.stages.match;

import java.util.List;
import za.co.screenwise.core.match.LexiconMatch;
import za.co.screenwise.core.match.LexiconMatcher;
import za.co.screenwise.core.normalise.NormalisedText;

/** A name matcher that asks the lexicon machinery: breaks the deterministic-names rule on purpose. */
public final class RestrictedNameViaLexicon {

    private RestrictedNameViaLexicon() {}

    public static List<LexiconMatch> match(LexiconMatcher lexicon, List<NormalisedText> candidates) {
        return lexicon.match(candidates);
    }
}
