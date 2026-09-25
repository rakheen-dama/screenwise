package za.co.screenwise.core.match;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.MatchMode;
import za.co.screenwise.core.engine.EvidenceRef;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.SignalSource;
import za.co.screenwise.core.normalise.DefaultNormaliser;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;
import za.co.screenwise.core.testsupport.SyntheticTokens;

class LexiconMatcherTest {

    private static final Normaliser NORMALISER = new DefaultNormaliser();

    private static List<LexiconMatch> match(List<LexiconEntry> entries, String input) {
        LexiconMatcher matcher = LexiconMatcher.build(entries, NORMALISER);
        return matcher.match(candidate(input));
    }

    private static NormalisedText candidate(String input) {
        return NORMALISER.normalise(input).getFirst();
    }

    private static List<String> ids(List<LexiconMatch> matches) {
        return matches.stream().map(match -> match.entry().id()).toList();
    }

    @Test
    void matchesATermAsAWholeWordWithItsSpanInTheOriginalText() {
        List<LexiconMatch> matches = match(List.of(SyntheticTokens.badword()), "The ZZBADWORD club");

        assertThat(matches).singleElement().satisfies(match -> {
            assertThat(match.entry().id()).isEqualTo("LEX-zz-0001");
            assertThat(match.start()).isEqualTo(4);
            assertThat(match.end()).isEqualTo(13);
        });
    }

    @Test
    void reportsSpansInOriginalCodePointsWhenNormalisationChangesLength() {
        // The ligature before the term expands to two code points; the span still points at the original.
        List<LexiconMatch> matches = match(List.of(SyntheticTokens.badword()), "ﬁ zzbadword");

        assertThat(matches).singleElement().satisfies(match -> {
            assertThat(match.start()).isEqualTo(2);
            assertThat(match.end()).isEqualTo(11);
        });
    }

    @Test
    void doesNotMatchInsideALongerInnocentWord() {
        for (String innocent : SyntheticTokens.INNOCENT_CONTAINING_BADWORD) {
            assertThat(match(List.of(SyntheticTokens.badword()), "the " + innocent + " club"))
                    .as("innocent word of %d code points", innocent.length())
                    .isEmpty();
        }
    }

    @Test
    void matchesVariantsAndNormalisesTermsLikeInput() {
        LexiconEntry entry = new LexiconEntry(
                "LEX-zz-0009",
                "zzbadword",
                List.of("ZZBADWERD"),
                List.of("en"),
                Category.PROFANITY,
                Optional.empty(),
                Severity.HIGH,
                MatchMode.WHOLE_WORD,
                0,
                List.of(),
                EntryStatus.ACTIVE,
                "synthetic fixture",
                "");

        assertThat(ids(match(List.of(entry), "zzbadwerd"))).containsExactly("LEX-zz-0009");
    }

    @Test
    void matchesEveryModeAsAWholeWordForNow() {
        LexiconEntry stem = withMode(SyntheticTokens.slur(), MatchMode.ANYWHERE);

        assertThat(ids(match(List.of(stem), "zzslur"))).containsExactly("LEX-zz-0002");
        // SKELETON: completed by T-021, where ANYWHERE and STEM match inside words.
        assertThat(match(List.of(stem), "prezzslur")).isEmpty();
    }

    @Test
    void ignoresEntriesThatAreNotActive() {
        LexiconEntry retired = withStatus(SyntheticTokens.badword(), EntryStatus.RETIRED);

        assertThat(match(List.of(retired), "zzbadword")).isEmpty();
    }

    @Test
    void findsEveryEntryInOneText() {
        List<LexiconEntry> entries = List.of(SyntheticTokens.badword(), SyntheticTokens.mild());

        assertThat(ids(match(entries, "zzmild zzbadword zzmild")))
                .containsExactlyInAnyOrder("LEX-zz-0003", "LEX-zz-0001", "LEX-zz-0003");
    }

    @Test
    void aMatchBecomesALexiconSignalCarryingTheEntryButNotTheText() {
        LexiconMatch match = match(List.of(SyntheticTokens.slur()), "zzslur").getFirst();

        assertThat(match.toSignal())
                .isEqualTo(new Signal(
                        SignalSource.LEXICON,
                        Category.HATE_SPEECH,
                        Optional.of(TargetGroup.RACE),
                        Severity.SEVERE,
                        1.0,
                        new EvidenceRef("LEX-zz-0002")));
    }

    private static LexiconEntry withMode(LexiconEntry e, MatchMode mode) {
        return new LexiconEntry(
                e.id(),
                e.term(),
                e.variants(),
                e.languages(),
                e.category(),
                e.targetGroup(),
                e.severity(),
                mode,
                e.fuzzyTolerance(),
                e.allowPhrases(),
                e.status(),
                e.provenance(),
                e.notes());
    }

    private static LexiconEntry withStatus(LexiconEntry e, EntryStatus status) {
        return new LexiconEntry(
                e.id(),
                e.term(),
                e.variants(),
                e.languages(),
                e.category(),
                e.targetGroup(),
                e.severity(),
                e.matchMode(),
                e.fuzzyTolerance(),
                e.allowPhrases(),
                status,
                e.provenance(),
                e.notes());
    }
}
