package za.co.screenwise.core.data;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * One row of a lexicon file: an offensive term and what the engine needs to know about it. The
 * format is documented in data/lexicon/README.md; {@link LexiconLoader} enforces its rules, this
 * record only copies its lists and rejects nulls.
 *
 * <p>{@link #toString()} shows the id only, so logging an entry cannot leak its term.
 *
 * @param id stable id, {@code LEX-<lang>-<number>}
 * @param term canonical spelling, lower case
 * @param variants known alternative spellings, lower case; obfuscations are left to normalisation
 * @param languages BCP 47 tags or lower-case variety names, at least one; or {@link LanguageTag#ALL}
 *     alone for a {@linkplain #isUniversal() universal} entry
 * @param category what kind of harm
 * @param targetGroup the group attacked; always present for {@link Category#HATE_SPEECH} in curated data
 * @param severity {@link Severity#LOW} to {@link Severity#SEVERE}
 * @param matchMode where the term may match
 * @param fuzzyTolerance edit distance allowed, 0 to 2
 * @param allowPhrases innocent contexts containing the term; a hit inside one is cancelled
 * @param status only {@link EntryStatus#ACTIVE} entries are screened
 * @param provenance who supplied it, when, and from what source
 * @param notes context for reviewers, possibly empty
 */
public record LexiconEntry(
        String id,
        String term,
        List<String> variants,
        List<String> languages,
        Category category,
        Optional<TargetGroup> targetGroup,
        Severity severity,
        MatchMode matchMode,
        int fuzzyTolerance,
        List<String> allowPhrases,
        EntryStatus status,
        String provenance,
        String notes) {

    public LexiconEntry {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(term, "term");
        variants = List.copyOf(variants);
        languages = List.copyOf(languages);
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(targetGroup, "targetGroup");
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(matchMode, "matchMode");
        allowPhrases = List.copyOf(allowPhrases);
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(provenance, "provenance");
        Objects.requireNonNull(notes, "notes");
    }

    /**
     * Whether this entry is blocked in every language: its only language is {@link LanguageTag#ALL}.
     * Nothing that depends on the language of the text weakens a universal entry. No allow-phrase
     * cancels it, a near miss on a benign word sends the text to review instead of being dropped, and
     * the locale hint never lowers its signal (docs/design/04-tier1-pipeline.md, section 5.2).
     */
    public boolean isUniversal() {
        return languages.size() == 1 && languages.getFirst().equals(LanguageTag.ALL);
    }

    @Override
    public String toString() {
        return "LexiconEntry[id=" + id + "]";
    }
}
