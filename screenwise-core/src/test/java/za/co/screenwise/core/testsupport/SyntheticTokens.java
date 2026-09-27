package za.co.screenwise.core.testsupport;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.LanguageTag;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.MatchMode;
import za.co.screenwise.core.data.RestrictedListType;
import za.co.screenwise.core.data.RestrictedMatchRule;
import za.co.screenwise.core.data.RestrictedName;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * The synthetic tokens every test uses in place of real offensive language, their obfuscations,
 * and entries built from them. Shared with other modules through the core test-jar.
 *
 * <p>The obfuscations are the evasions normalisation must undo (docs/design/04-tier1-pipeline.md,
 * section 5.1). The file is plain ASCII: the non-ASCII characters are written as escapes.
 */
public final class SyntheticTokens {

    /** Profanity, HIGH. */
    public static final String BADWORD = "zzbadword";

    /** Severe hate term aimed at a race. Six code points: just long enough for fuzzy tolerance 1. */
    public static final String SLUR = "zzslur";

    /** Low-severity colloquialism. */
    public static final String MILD = "zzmild";

    /**
     * Universal PROFANITY, SEVERE, fuzzy tolerance 1: blocked in every language (T-048). The example
     * data seeds it with {@link #EVERYWHERE_NEAR_MISS} and itself in the benign vocabulary.
     */
    public static final String EVERYWHERE = "zzeverywhere";

    /** A benign word one substitution from {@link #EVERYWHERE}. */
    public static final String EVERYWHERE_NEAR_MISS = "zzeverywhery";

    /** Restricted client brand. */
    public static final String BRAND = "zzbrand";

    /** Innocent words that contain a synthetic token, for Scunthorpe-problem tests. */
    public static final List<String> INNOCENT_CONTAINING_BADWORD = List.of("zzbadwordville", "prezzbadword");

    /** Ways people disguise {@link #BADWORD}. */
    public static final List<String> BADWORD_OBFUSCATIONS = List.of(
            "zzb4dw0rd", // leetspeak
            "ZZBADWORD", // case
            "zzbaaadwooord", // stretched
            "z z b a d w o r d", // spaced
            "zz.bad.word", // punctuation separators
            "zzbad\u200Bword", // zero-width space
            "zzb\u0430dword", // Cyrillic a
            "\uFF5A\uFF5A\uFF42\uFF41\uFF44\uFF57\uFF4F\uFF52\uFF44", // full-width letters
            "zzb\u00E1dword"); // diacritic

    /** Ways people disguise {@link #SLUR}. */
    public static final List<String> SLUR_OBFUSCATIONS = List.of("zzs1ur", "ZZSLUR", "zzsluuur", "z-z-s-l-u-r");

    /** Ways people disguise {@link #BRAND}. */
    public static final List<String> BRAND_OBFUSCATIONS = List.of("zzbr4nd", "ZZBRAND", "zz brand", "zzbr\u0430nd");

    private SyntheticTokens() {}

    /** An ACTIVE whole-word entry with no variants, allow-phrases or fuzzy tolerance. */
    public static LexiconEntry lexiconEntry(String id, String term, Category category, Severity severity) {
        return new LexiconEntry(
                id,
                term,
                List.of(),
                List.of("en"),
                category,
                category.requiresTargetGroup() ? Optional.of(TargetGroup.RACE) : Optional.empty(),
                severity,
                MatchMode.WHOLE_WORD,
                0,
                List.of(),
                EntryStatus.ACTIVE,
                "synthetic fixture",
                "");
    }

    /** {@link #BADWORD} as PROFANITY, HIGH. */
    public static LexiconEntry badword() {
        return lexiconEntry("LEX-zz-0001", BADWORD, Category.PROFANITY, Severity.HIGH);
    }

    /** {@link #SLUR} as HATE_SPEECH aimed at RACE, SEVERE. */
    public static LexiconEntry slur() {
        return lexiconEntry("LEX-zz-0002", SLUR, Category.HATE_SPEECH, Severity.SEVERE);
    }

    /** {@link #EVERYWHERE} as a universal PROFANITY entry, SEVERE, whole word, fuzzy tolerance 1. */
    public static LexiconEntry everywhere() {
        return new LexiconEntry(
                "LEX-all-0001",
                EVERYWHERE,
                List.of(),
                List.of(LanguageTag.ALL),
                Category.PROFANITY,
                Optional.empty(),
                Severity.SEVERE,
                MatchMode.WHOLE_WORD,
                1,
                List.of(),
                EntryStatus.ACTIVE,
                "synthetic fixture",
                "");
    }

    /** {@link #MILD} as PROFANITY, LOW. */
    public static LexiconEntry mild() {
        return lexiconEntry("LEX-zz-0003", MILD, Category.PROFANITY, Severity.LOW);
    }

    /** {@link #BRAND} as an ACTIVE client brand matched as a whole word. */
    public static RestrictedName brand() {
        return new RestrictedName(
                "RN-0001",
                BRAND,
                List.of(),
                RestrictedListType.CLIENT_BRAND,
                RestrictedMatchRule.CONTAINS_WORD,
                List.of(),
                List.of(),
                "synthetic fixture",
                "engineering",
                LocalDate.of(2027, 1, 1),
                EntryStatus.ACTIVE);
    }
}
