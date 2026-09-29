package za.co.screenwise.core.testsupport;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Synthetic group names over {@link ReferenceData}, fixed by a seed: what the latency benchmarks
 * screen (T-038). One to six words, mostly benign vocabulary with an occasional capital, unknown
 * word, number or emoji, and in about one name in six a word the engine must catch: an exact
 * lexicon term, a leet spelling of one, a fuzzy near-miss, a restricted name or a term glued inside
 * a longer word. At most 100 code points, the group-name limit.
 */
public final class GroupNameCorpus {

    /** The group-name limit in code points. */
    public static final int MAX_CODE_POINTS = 100;

    private static final String[] EXTRAS = {"FC", "2026", "Club", "SA", "#1", "⚽", "🎉", "&", "ZA"};

    private GroupNameCorpus() {}

    /** {@code size} names from {@code seed}; the same arguments give the same list. */
    public static List<String> generate(int size, long seed) {
        SplittableRandom random = new SplittableRandom(seed);
        List<String> vocabulary = ReferenceData.vocabulary();
        List<String> names = new ArrayList<>(size);
        StringBuilder name = new StringBuilder();
        for (int n = 0; n < size; n++) {
            name.setLength(0);
            int words = 1 + random.nextInt(3) + random.nextInt(4);
            int flagged = random.nextInt(6) == 0 ? random.nextInt(words) : -1;
            for (int w = 0; w < words; w++) {
                if (w > 0) {
                    name.append(' ');
                }
                name.append(w == flagged ? flaggedWord(random) : ordinaryWord(random, vocabulary));
            }
            names.add(truncate(name.toString()));
        }
        return List.copyOf(names);
    }

    private static String ordinaryWord(SplittableRandom random, List<String> vocabulary) {
        int roll = random.nextInt(100);
        if (roll < 8) {
            return randomLetters(random, 3 + random.nextInt(8));
        }
        if (roll < 14) {
            return EXTRAS[random.nextInt(EXTRAS.length)];
        }
        // Vocabulary tokens are a to z and one BMP letter with a mark, so a char is a code point here.
        String word = vocabulary.get(random.nextInt(vocabulary.size()));
        return roll < 50 ? Character.toUpperCase(word.charAt(0)) + word.substring(1) : word;
    }

    private static String flaggedWord(SplittableRandom random) {
        String term = ReferenceData.term(random.nextInt(ReferenceData.ENTRIES - ReferenceData.FUZZY_ENTRIES));
        return switch (random.nextInt(5)) {
            case 0 -> term;
            case 1 -> term.replace('a', '4').replace('e', '3');
            case 2 ->
                ReferenceData.nearMiss(ReferenceData.fuzzyTerms().get(random.nextInt(ReferenceData.FUZZY_ENTRIES)));
            case 3 -> ReferenceData.restrictedName(random.nextInt(ReferenceData.NAMES));
            default -> randomLetters(random, 3) + term + randomLetters(random, 2);
        };
    }

    private static String randomLetters(SplittableRandom random, int length) {
        char[] letters = new char[length];
        for (int i = 0; i < length; i++) {
            letters[i] = (char) ('a' + random.nextInt(26));
        }
        return new String(letters);
    }

    private static String truncate(String name) {
        if (name.codePointCount(0, name.length()) <= MAX_CODE_POINTS) {
            return name;
        }
        return name.substring(0, name.offsetByCodePoints(0, MAX_CODE_POINTS)).strip();
    }
}
