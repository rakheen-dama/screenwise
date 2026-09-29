package za.co.screenwise.core.match;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.RestrictedMatchRule;
import za.co.screenwise.core.data.RestrictedName;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.normalise.Step;
import za.co.screenwise.core.normalise.Words;

/**
 * Finds restricted names (docs/design/08-restricted-names.md) in the normalised candidates of one
 * input, by their rule: EXACT when the name or an alias is all the words there are, CONTAINS_WORD
 * when it appears as whole words, and CONTAINS_WITH_QUALIFIER when one of the entry's qualifiers
 * appears as a word too. An entry's exception phrases cancel the hits they cover. Deterministic;
 * never fuzzy, never scored. Built once per snapshot; immutable and thread-safe.
 */
public final class RestrictedNameMatcher {

    /** What an automaton pattern spells for its entry. */
    private enum Kind {
        NAME,
        QUALIFIER,
        EXCEPTION
    }

    private final AhoCorasick automaton;
    private final RestrictedName[] entries;
    private final int[] entryOfPattern;
    private final Kind[] kindOfPattern;

    private RestrictedNameMatcher(
            AhoCorasick automaton, RestrictedName[] entries, int[] entryOfPattern, Kind[] kindOfPattern) {
        this.automaton = automaton;
        this.entries = entries;
        this.entryOfPattern = entryOfPattern;
        this.kindOfPattern = kindOfPattern;
    }

    /**
     * Indexes the {@link EntryStatus#ACTIVE} entries; others are left out. Each exception phrase is
     * indexed in its primary form and with its separators removed, as the lexicon's allow-phrases are,
     * so a phrase run together is still recognised.
     *
     * @throws IllegalArgumentException naming the entry and the field, never the value, if a name,
     *     alias, qualifier or exception of an ACTIVE entry normalises to nothing
     */
    public static RestrictedNameMatcher build(List<RestrictedName> names, Normaliser normaliser) {
        List<RestrictedName> active = new ArrayList<>();
        List<int[]> patterns = new ArrayList<>();
        List<Integer> owners = new ArrayList<>();
        List<Kind> kinds = new ArrayList<>();
        for (RestrictedName name : names) {
            if (name.status() != EntryStatus.ACTIVE) {
                continue;
            }
            int index = active.size();
            active.add(name);
            List<String> spellings = new ArrayList<>(name.aliases());
            spellings.addFirst(name.name());
            for (int i = 0; i < spellings.size(); i++) {
                patterns.add(Patterns.nonEmpty(
                        Patterns.of(spellings.get(i), normaliser), name.id(), i == 0 ? "name" : "alias " + i));
                owners.add(index);
                kinds.add(Kind.NAME);
            }
            for (int i = 0; i < name.qualifiers().size(); i++) {
                patterns.add(Patterns.nonEmpty(
                        Patterns.of(name.qualifiers().get(i), normaliser), name.id(), "qualifier " + (i + 1)));
                owners.add(index);
                kinds.add(Kind.QUALIFIER);
            }
            for (int i = 0; i < name.exceptions().size(); i++) {
                String exception = name.exceptions().get(i);
                int[] primary =
                        Patterns.nonEmpty(Patterns.of(exception, normaliser), name.id(), "exception " + (i + 1));
                int[] flat = Patterns.flat(exception, normaliser);
                patterns.add(primary);
                owners.add(index);
                kinds.add(Kind.EXCEPTION);
                if (flat.length > 0 && flat.length != primary.length) {
                    patterns.add(flat);
                    owners.add(index);
                    kinds.add(Kind.EXCEPTION);
                }
            }
        }
        return new RestrictedNameMatcher(
                AhoCorasick.build(patterns),
                active.toArray(RestrictedName[]::new),
                owners.stream().mapToInt(Integer::intValue).toArray(),
                kinds.toArray(Kind[]::new));
    }

    /**
     * The entries whose rule some candidate satisfies, at most once each. The rule is judged within
     * one candidate: a name, its qualifier and EXACT's "no other words" must all hold in the same
     * reading of the text. Names, qualifiers and exceptions bind as whole words; in the flat
     * candidate ({@link Step#FLAT}) a name or exception must be the whole candidate. A hit inside an
     * occurrence of one of its own entry's exceptions, found in any candidate, is cancelled. Each
     * entry is reported at its first remaining hit, primary candidate first.
     *
     * @param candidates the normaliser's candidates for one input, primary first
     * @throws IllegalArgumentException if there is no candidate or the first is not the primary
     */
    public List<RestrictedNameMatch> match(List<NormalisedText> candidates) {
        if (candidates.isEmpty() || !candidates.getFirst().isPrimary()) {
            throw new IllegalArgumentException("the first candidate must be the primary one");
        }
        // Work is proportional to the hits in this text, not to the size of the list.
        List<RestrictedNameMatch> names = new ArrayList<>();
        List<RestrictedNameMatch> exceptions = new ArrayList<>();
        List<RestrictedNameMatch> inCandidate = new ArrayList<>();
        Set<String> qualified = new HashSet<>();
        for (NormalisedText candidate : candidates) {
            boolean flat = candidate.derivedBy(Step.FLAT);
            inCandidate.clear();
            qualified.clear();
            automaton.search(candidate, (pattern, start, end) -> {
                RestrictedName entry = entries[entryOfPattern[pattern]];
                Kind kind = kindOfPattern[pattern];
                if (!binds(kind, entry, flat, candidate, start, end)) {
                    return;
                }
                RestrictedNameMatch hit =
                        new RestrictedNameMatch(entry, candidate.originalStart(start), candidate.originalEnd(end - 1));
                switch (kind) {
                    case NAME -> inCandidate.add(hit);
                    case QUALIFIER -> qualified.add(entry.id());
                    case EXCEPTION -> exceptions.add(hit);
                }
            });
            for (RestrictedNameMatch name : inCandidate) {
                if (!name.entry().matchRule().needsQualifiers()
                        || qualified.contains(name.entry().id())) {
                    names.add(name);
                }
            }
        }
        if (names.isEmpty()) {
            return List.of();
        }
        List<RestrictedNameMatch> matches = new ArrayList<>();
        Set<String> reported = new HashSet<>();
        for (RestrictedNameMatch name : names) {
            if (!coveredByException(name, exceptions)
                    && reported.add(name.entry().id())) {
                matches.add(name);
            }
        }
        return matches;
    }

    private static boolean binds(
            Kind kind, RestrictedName entry, boolean flat, NormalisedText text, int start, int end) {
        if (!Words.isWholeWord(text, start, end)) {
            return false;
        }
        if (kind == Kind.QUALIFIER) {
            return true;
        }
        boolean wholeInput = flat || (kind == Kind.NAME && entry.matchRule() == RestrictedMatchRule.EXACT);
        // O(length) per hit; hits are rare.
        return !wholeInput || Words.noWordsOutside(text, start, end);
    }

    private static boolean coveredByException(RestrictedNameMatch name, List<RestrictedNameMatch> exceptions) {
        for (RestrictedNameMatch exception : exceptions) {
            if (exception.entry().id().equals(name.entry().id())
                    && exception.start() <= name.start()
                    && name.end() <= exception.end()) {
                return true;
            }
        }
        return false;
    }
}
