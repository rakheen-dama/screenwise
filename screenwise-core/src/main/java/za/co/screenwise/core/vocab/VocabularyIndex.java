package za.co.screenwise.core.vocab;

import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.data.VocabularyKind;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.normalise.Normaliser;
import za.co.screenwise.core.normalise.Words;

/**
 * Every benign token from every vocabulary file, normalised like input, with the {@linkplain
 * VocabularyKind kinds} it is listed under. Built once per snapshot; immutable and thread-safe.
 *
 * <p>A token of the input is known when the index holds it whole, or when it is joined by
 * apostrophes or hyphens and every part is known. A one-letter part next to an apostrophe is a
 * clitic ({@code 's}, {@code 'n}, {@code o'}) and is skipped, provided another part counts. Joiners
 * compare in their ASCII form ({@link Words#canonicalJoiner}).
 *
 * <p>An emoji token counts as known when a vocabulary lists it, and is not counted at all when none
 * does: decoration ({@code ★}, {@code 🔥}, {@code ®}) neither raises nor lowers coverage, and an
 * offensive emoji is the lexicon's to match, not coverage's.
 *
 * <p>The tokens are packed into one byte array as UTF-8, each behind its length and a kinds mask,
 * and found through an open-addressing table of offsets. For 2 million tokens that is about a sixth
 * of a {@code HashSet<String>}, and a lookup hashes and compares the input's code points in place,
 * allocating nothing (see VocabularyIndexScaleTest).
 */
public final class VocabularyIndex {

    /** A token's UTF-8 form must fit its one-byte length; no screened word comes near it. */
    static final int MAX_TOKEN_BYTES = 255;

    private static final int HEADER = 2;

    private static final int FNV_OFFSET = 0x811C9DC5;
    private static final int FNV_PRIME = 0x01000193;

    private final byte[] entries;
    private final int[] slots;
    private final int size;

    private VocabularyIndex(byte[] entries, int[] slots, int size) {
        this.entries = entries;
        this.slots = slots;
        this.size = size;
    }

    /**
     * Indexes the tokens of every file through the primary candidate of {@code normaliser}. A token
     * that normalises to nothing, or to more than {@value #MAX_TOKEN_BYTES} UTF-8 bytes, is left out.
     */
    public static VocabularyIndex build(List<BenignVocabulary> vocabularies, Normaliser normaliser) {
        Map<String, Integer> kinds = new LinkedHashMap<>();
        for (BenignVocabulary vocabulary : vocabularies) {
            int kind = bit(vocabulary.kind());
            for (String token : vocabulary.tokens()) {
                String canonical = canonical(normaliser.normalise(token).getFirst());
                int bytes = canonical.getBytes(StandardCharsets.UTF_8).length;
                if (bytes > 0 && bytes <= MAX_TOKEN_BYTES) {
                    kinds.merge(canonical, kind, (a, b) -> a | b);
                }
            }
        }
        int total = 0;
        for (String token : kinds.keySet()) {
            total += HEADER + token.getBytes(StandardCharsets.UTF_8).length;
        }
        byte[] entries = new byte[total];
        int[] slots = new int[kinds.isEmpty() ? 0 : kinds.size() + kinds.size() * 2 / 3 + 1];
        int offset = 0;
        for (Map.Entry<String, Integer> token : kinds.entrySet()) {
            byte[] utf8 = token.getKey().getBytes(StandardCharsets.UTF_8);
            entries[offset] = (byte) utf8.length;
            entries[offset + 1] = (byte) token.getValue().intValue();
            System.arraycopy(utf8, 0, entries, offset + HEADER, utf8.length);
            int slot = slotOf(hash(token.getKey()), slots.length);
            while (slots[slot] != 0) {
                slot = next(slot, slots.length);
            }
            slots[slot] = offset + 1;
            offset += HEADER + utf8.length;
        }
        return new VocabularyIndex(entries, slots, kinds.size());
    }

    /** Coverage of {@code text}, which should be the primary candidate. */
    public Coverage coverage(NormalisedText text) {
        Counter counter = new Counter(text);
        Words.forEachToken(text, counter);
        return new Coverage(counter.tokens, counter.known, counter.longestUnknown);
    }

    /**
     * The kinds {@code [start, end)} of {@code text} is listed under as a whole token, empty when it
     * is not listed. Parts of a joined token are not consulted.
     */
    public Set<VocabularyKind> kinds(NormalisedText text, int start, int end) {
        int mask = lookup(text, start, end);
        Set<VocabularyKind> kinds = EnumSet.noneOf(VocabularyKind.class);
        for (VocabularyKind kind : VocabularyKind.values()) {
            if ((mask & bit(kind)) != 0) {
                kinds.add(kind);
            }
        }
        return kinds;
    }

    /** Distinct tokens indexed. */
    public int size() {
        return size;
    }

    /** Bytes held by the two arrays, for measurement. */
    long arrayBytes() {
        return entries.length + 4L * slots.length;
    }

    private boolean isKnown(NormalisedText text, int start, int end) {
        if (lookup(text, start, end) != 0) {
            return true;
        }
        boolean counted = false;
        int partStart = start;
        for (int i = start; i <= end; i++) {
            if (i < end && !Words.isJoiner(text.codePointAt(i))) {
                continue;
            }
            if (partStart == start && i == end) {
                return false;
            }
            boolean clitic = i - partStart == 1
                    && ((partStart > start && Words.isApostrophe(text.codePointAt(partStart - 1)))
                            || (i < end && Words.isApostrophe(text.codePointAt(i))));
            if (!clitic) {
                if (lookup(text, partStart, i) == 0) {
                    return false;
                }
                counted = true;
            }
            partStart = i + 1;
        }
        return counted;
    }

    /** The kinds mask of the whole token {@code [start, end)}, 0 when it is not listed. */
    private int lookup(NormalisedText text, int start, int end) {
        if (slots.length == 0) {
            return 0;
        }
        int hash = FNV_OFFSET;
        for (int i = start; i < end; i++) {
            hash = step(hash, Words.canonicalJoiner(text.codePointAt(i)));
        }
        for (int slot = slotOf(finish(hash), slots.length); slots[slot] != 0; slot = next(slot, slots.length)) {
            int offset = slots[slot] - 1;
            if (sameToken(offset, text, start, end)) {
                return entries[offset + 1];
            }
        }
        return 0;
    }

    /**
     * Compares the stored UTF-8 with the span's code points, encoding them as it goes. A lone
     * surrogate encodes as three bytes here but was stored as {@code ?}, so it never matches, which is
     * the right answer for text no vocabulary can hold.
     */
    private boolean sameToken(int offset, NormalisedText text, int start, int end) {
        int position = offset + HEADER;
        int limit = position + (entries[offset] & 0xFF);
        for (int i = start; i < end; i++) {
            int codePoint = Words.canonicalJoiner(text.codePointAt(i));
            int length = codePoint < 0x80 ? 1 : codePoint < 0x800 ? 2 : codePoint < 0x10000 ? 3 : 4;
            if (position + length > limit) {
                return false;
            }
            int lead = switch (length) {
                case 1 -> codePoint;
                case 2 -> 0xC0 | (codePoint >> 6);
                case 3 -> 0xE0 | (codePoint >> 12);
                default -> 0xF0 | (codePoint >> 18);
            };
            if (entries[position] != (byte) lead) {
                return false;
            }
            for (int k = 1; k < length; k++) {
                if (entries[position + k] != (byte) (0x80 | ((codePoint >> (6 * (length - 1 - k))) & 0x3F))) {
                    return false;
                }
            }
            position += length;
        }
        return position == limit;
    }

    private static int bit(VocabularyKind kind) {
        return switch (kind) {
            case NAME -> 1;
            case PLACE -> 2;
            case WORD -> 4;
        };
    }

    private static String canonical(NormalisedText token) {
        StringBuilder canonical = new StringBuilder(token.length());
        for (int i = 0; i < token.length(); i++) {
            canonical.appendCodePoint(Words.canonicalJoiner(token.codePointAt(i)));
        }
        return canonical.toString();
    }

    private static int hash(String token) {
        int hash = FNV_OFFSET;
        for (int i = 0; i < token.length(); ) {
            int codePoint = token.codePointAt(i);
            hash = step(hash, codePoint);
            i += Character.charCount(codePoint);
        }
        return finish(hash);
    }

    /** FNV-1a over code points, finished with MurmurHash3's mixer so the high bits are spread. */
    private static int step(int hash, int codePoint) {
        return (hash ^ codePoint) * FNV_PRIME;
    }

    private static int finish(int hash) {
        int mixed = hash;
        mixed ^= mixed >>> 16;
        mixed *= 0x85EBCA6B;
        mixed ^= mixed >>> 13;
        mixed *= 0xC2B2AE35;
        mixed ^= mixed >>> 16;
        return mixed;
    }

    /** Maps a hash onto {@code [0, capacity)} by multiplying, so the table need not be a power of two. */
    private static int slotOf(int hash, int capacity) {
        return (int) (((hash & 0xFFFFFFFFL) * capacity) >>> 32);
    }

    private static int next(int slot, int capacity) {
        return slot + 1 == capacity ? 0 : slot + 1;
    }

    /** Counts one input's tokens; one per call, never per token. */
    private final class Counter implements Words.Spans {

        private final NormalisedText text;
        private int tokens;
        private int known;
        private int longestUnknown;

        Counter(NormalisedText text) {
            this.text = text;
        }

        @Override
        public void word(int start, int end) {
            boolean isKnown = isKnown(text, start, end);
            if (!isKnown && Words.isEmojiToken(text, start)) {
                return;
            }
            tokens++;
            if (isKnown) {
                known++;
            } else {
                longestUnknown = Math.max(longestUnknown, end - start);
            }
        }
    }
}
