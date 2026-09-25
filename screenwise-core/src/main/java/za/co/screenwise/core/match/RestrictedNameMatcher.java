package za.co.screenwise.core.match;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.RestrictedName;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.normalise.Words;

/**
 * Finds restricted names (docs/design/08-restricted-names.md) by their rule: EXACT when the name or
 * an alias is all the words there are, CONTAINS_WORD when it appears as whole words, and
 * CONTAINS_WITH_QUALIFIER when one of the entry's qualifiers appears as a word too. Deterministic;
 * never fuzzy, never scored. Built once per snapshot; immutable and thread-safe.
 */
// SKELETON: completed by T-023 (exception phrases, verified-owner claims, every normalised candidate)
public final class RestrictedNameMatcher {

    private final AhoCorasick automaton;
    private final RestrictedName[] entries;
    private final int[] entryOfPattern;
    private final boolean[] isQualifier;

    private RestrictedNameMatcher(
            AhoCorasick automaton, RestrictedName[] entries, int[] entryOfPattern, boolean[] isQualifier) {
        this.automaton = automaton;
        this.entries = entries;
        this.entryOfPattern = entryOfPattern;
        this.isQualifier = isQualifier;
    }

    /** Indexes the {@link EntryStatus#ACTIVE} entries; others are left out. */
    public static RestrictedNameMatcher build(List<RestrictedName> names, Normaliser normaliser) {
        List<RestrictedName> active = new ArrayList<>();
        List<int[]> patterns = new ArrayList<>();
        List<Integer> owners = new ArrayList<>();
        List<Boolean> qualifiers = new ArrayList<>();
        for (RestrictedName name : names) {
            if (name.status() != EntryStatus.ACTIVE) {
                continue;
            }
            int index = active.size();
            active.add(name);
            List<String> spellings = new ArrayList<>(name.aliases());
            spellings.addFirst(name.name());
            for (String spelling : spellings) {
                patterns.add(Patterns.of(spelling, normaliser));
                owners.add(index);
                qualifiers.add(false);
            }
            for (String qualifier : name.qualifiers()) {
                patterns.add(Patterns.of(qualifier, normaliser));
                owners.add(index);
                qualifiers.add(true);
            }
        }
        boolean[] isQualifier = new boolean[qualifiers.size()];
        for (int i = 0; i < isQualifier.length; i++) {
            isQualifier[i] = qualifiers.get(i);
        }
        return new RestrictedNameMatcher(
                AhoCorasick.build(patterns),
                active.toArray(RestrictedName[]::new),
                owners.stream().mapToInt(Integer::intValue).toArray(),
                isQualifier);
    }

    /** The entries whose rule {@code text} satisfies, at most once each, at the first qualifying name. */
    public List<RestrictedNameMatch> match(NormalisedText text) {
        int[] nameStart = new int[entries.length];
        int[] nameEnd = new int[entries.length];
        boolean[] qualified = new boolean[entries.length];
        Arrays.fill(nameStart, -1);
        automaton.search(text, (pattern, start, end) -> {
            int entry = entryOfPattern[pattern];
            if (!Words.isWholeWord(text, start, end)) {
                return;
            }
            if (isQualifier[pattern]) {
                qualified[entry] = true;
            } else if (nameStart[entry] < 0 && satisfiesPosition(entries[entry], text, start, end)) {
                nameStart[entry] = start;
                nameEnd[entry] = end;
            }
        });
        List<RestrictedNameMatch> matches = new ArrayList<>();
        for (int entry = 0; entry < entries.length; entry++) {
            if (nameStart[entry] >= 0 && (!entries[entry].matchRule().needsQualifiers() || qualified[entry])) {
                matches.add(new RestrictedNameMatch(
                        entries[entry], text.originalStart(nameStart[entry]), text.originalEnd(nameEnd[entry] - 1)));
            }
        }
        return matches;
    }

    private static boolean satisfiesPosition(RestrictedName entry, NormalisedText text, int start, int end) {
        return switch (entry.matchRule()) {
            case EXACT -> Words.noWordsOutside(text, start, end);
            case CONTAINS_WORD, CONTAINS_WITH_QUALIFIER -> true;
        };
    }
}
