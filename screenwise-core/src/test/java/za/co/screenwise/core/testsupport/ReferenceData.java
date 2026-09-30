package za.co.screenwise.core.testsupport;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import za.co.screenwise.core.EngineSnapshot;
import za.co.screenwise.core.SnapshotBuilder;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.LexiconLoader;
import za.co.screenwise.core.data.MatchMode;
import za.co.screenwise.core.data.RestrictedListType;
import za.co.screenwise.core.data.RestrictedMatchRule;
import za.co.screenwise.core.data.RestrictedName;
import za.co.screenwise.core.data.VocabularyKind;
import za.co.screenwise.core.policy.PolicyProfile;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * The engine's reference data size (ADR 0003), all synthetic and fixed by seeds: 50,000 lexicon
 * entries, 2,000 of them fuzzy, 1,000 restricted names and 2 million vocabulary tokens. Shared by
 * the scale test and the latency benchmarks (T-026, T-038), so both measure the same engine.
 */
public final class ReferenceData {

    public static final int ENTRIES = 50_000;
    public static final int FUZZY_ENTRIES = 2_000;
    public static final int NAMES = 1_000;
    public static final int TOKENS = 2_000_000;

    private static final MatchMode[] MODES = {
        MatchMode.WHOLE_WORD,
        MatchMode.WHOLE_WORD,
        MatchMode.WHOLE_WORD,
        MatchMode.PREFIX,
        MatchMode.STEM,
        MatchMode.ANYWHERE
    };

    private ReferenceData() {}

    /** Distinct lower-case tokens of 4 to 12 letters, one in 50 with a mark; built once, on first use. */
    public static List<String> vocabulary() {
        return Vocabulary.TOKENS;
    }

    /** The fuzzy entries' spellings: random letters, 6 to 12 of them. */
    public static List<String> fuzzyTerms() {
        return FuzzyTerms.TERMS;
    }

    /** A distinct synthetic term of 7 or more letters: {@code zz}, then {@code i} in base 26, padded with {@code q}. */
    public static String term(int i) {
        StringBuilder letters = new StringBuilder("zz");
        int rest = i;
        do {
            letters.append((char) ('a' + rest % 26));
            rest /= 26;
        } while (rest > 0);
        while (letters.length() < 7) {
            letters.append('q');
        }
        return letters.toString();
    }

    /** The spelling of restricted name {@code i}, below {@link #NAMES}. */
    public static String restrictedName(int i) {
        return "zzbrand" + term(i).substring(2);
    }

    /**
     * A snapshot of the reference data with the built-in profiles.
     *
     * @param extra entries beyond the reference lexicon, for a test that needs a term only one snapshot has
     */
    public static EngineSnapshot snapshot(long version, List<LexiconEntry> extra) {
        List<LexiconEntry> lexicon = new ArrayList<>(ENTRIES + extra.size());
        for (int i = 0; i < ENTRIES - FUZZY_ENTRIES; i++) {
            lexicon.add(entry("LEX-zz-" + i, term(i), MODES[i % MODES.length], 0, Severity.HIGH));
        }
        List<String> fuzzy = fuzzyTerms();
        for (int i = 0; i < FUZZY_ENTRIES; i++) {
            String spelling = fuzzy.get(i);
            int tolerance = spelling.length() >= LexiconLoader.MIN_LENGTH_FOR_TOLERANCE_2 ? 2 : 1;
            lexicon.add(entry("LEX-zf-" + i, spelling, MatchMode.WHOLE_WORD, tolerance, Severity.SEVERE));
        }
        lexicon.addAll(extra);
        List<RestrictedName> names = new ArrayList<>(NAMES);
        for (int i = 0; i < NAMES; i++) {
            names.add(new RestrictedName(
                    "RN-" + i,
                    restrictedName(i),
                    List.of(),
                    RestrictedListType.CLIENT_BRAND,
                    RestrictedMatchRule.CONTAINS_WORD,
                    List.of(),
                    List.of(),
                    "synthetic fixture",
                    "engineering",
                    LocalDate.of(2027, 1, 1),
                    EntryStatus.ACTIVE));
        }
        return new SnapshotBuilder(version)
                .lexicon(lexicon)
                .restrictedNames(names)
                .vocabularies(List.of(
                        new BenignVocabulary(VocabularyKind.WORD, List.of("en"), "synthetic", "n/a", vocabulary())))
                .profiles(PolicyProfile.builtIn())
                .build();
    }

    /** An active synthetic entry: SEVERE ones are hate speech against a race, the rest profanity. */
    public static LexiconEntry entry(String id, String term, MatchMode mode, int tolerance, Severity severity) {
        boolean hate = severity == Severity.SEVERE;
        return new LexiconEntry(
                id,
                term,
                List.of(),
                List.of("zu"),
                hate ? Category.HATE_SPEECH : Category.PROFANITY,
                hate ? Optional.of(TargetGroup.RACE) : Optional.empty(),
                severity,
                mode,
                tolerance,
                List.of(),
                EntryStatus.ACTIVE,
                "synthetic fixture",
                "");
    }

    /** {@code spelling} with its middle letter replaced: one substitution, within every fuzzy tolerance. */
    public static String nearMiss(String spelling) {
        int middle = spelling.length() / 2;
        return spelling.substring(0, middle)
                + (spelling.charAt(middle) == 'x' ? 'y' : 'x')
                + spelling.substring(middle + 1);
    }

    /**
     * Known words, an exact term, a leet form of another (derived), one substitution in a fuzzy
     * term, a restricted name and unknown words: 100 code points, so every stage has work.
     */
    public static String ordinaryName() {
        String name = String.join(" ", vocabulary().subList(0, 4)) + " " + term(1) + " "
                + term(0).replace('a', '4') + " " + nearMiss(fuzzyTerms().get(7)) + " " + restrictedName(3)
                + " qwxv plonkety";
        return name + " " + "x".repeat(Math.max(1, 99 - name.codePointCount(0, name.length())));
    }

    /** Initialised on first use: two million tokens take a second or two, and not every user needs them. */
    private static final class Vocabulary {
        static final List<String> TOKENS = generate();

        private static List<String> generate() {
            SplittableRandom random = new SplittableRandom(26);
            Set<String> seen = new HashSet<>(ReferenceData.TOKENS * 2);
            List<String> tokens = new ArrayList<>(ReferenceData.TOKENS);
            char[] letters = new char[12];
            while (tokens.size() < ReferenceData.TOKENS) {
                int length = 4 + random.nextInt(9);
                for (int i = 0; i < length; i++) {
                    letters[i] = (char) ('a' + random.nextInt(26));
                }
                if (random.nextInt(50) == 0) {
                    letters[random.nextInt(length)] = 'ŝ';
                }
                String token = new String(letters, 0, length);
                if (seen.add(token)) {
                    tokens.add(token);
                }
            }
            return List.copyOf(tokens);
        }
    }

    private static final class FuzzyTerms {
        static final List<String> TERMS = generate();

        private static List<String> generate() {
            SplittableRandom random = new SplittableRandom(27);
            List<String> terms = new ArrayList<>(FUZZY_ENTRIES);
            for (int i = 0; i < FUZZY_ENTRIES; i++) {
                StringBuilder letters = new StringBuilder();
                int length = 6 + random.nextInt(7);
                for (int k = 0; k < length; k++) {
                    letters.append((char) ('a' + random.nextInt(26)));
                }
                terms.add(letters.toString());
            }
            return List.copyOf(terms);
        }
    }
}
