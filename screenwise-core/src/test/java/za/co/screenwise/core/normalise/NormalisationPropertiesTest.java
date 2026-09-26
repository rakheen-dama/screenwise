package za.co.screenwise.core.normalise;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Laws of the pipeline over generated input, in plain JUnit: a fixed seed, so a failure names its
 * case by index, and the offending input is reported as code points, never as text.
 */
class NormalisationPropertiesTest {

    private static final int CAP = 16;
    private static final int INPUTS = 3_000;
    private static final int MAX_LENGTH = 100;
    private static final Normaliser NORMALISER = new DefaultNormaliser(CAP);

    /** Code points that exercise every step, mixed with ASCII and with anything at all. */
    private static final int[] POOL = {
        'a', 'b', 'd', 'z', 'w', 'o', 'r', 'Z', 'A', ' ', ' ', '-', '.', '_', '!', '@', '$', '|', '+', '0', '1', '3',
        '4', '5', '7', '8', '9', '2', 0x00E1, 0x00EA, 0x00EB, 0x0161, 0x1E13, 0x1E71, 0x1E45, 0x00F8, 0x00DF, 0x0130,
        0x0131, 0x0301, 0x0308, 0x032D, 0x0323, 0x0430, 0x0435, 0x043E, 0x0412, 0x0451, 0x03B1, 0x03BD, 0x039D, 0x03A3,
        0x03C3, 0x200B, 0x200D, 0x200C, 0x200E, 0x202E, 0x00AD, 0xFEFF, 0xFE0F, 0x20E3, 0x1F3FD, 0xE0067, 0x1F600,
        0x034F, 0x115F, 0x1160, 0x3164, 0xFFA0, 0x17B4, 0x180B, 0xFFF0, 0xE0FFF, 0x20DD, 0x0903, 0x0488, 0xFDFA,
        0x1F44D, 0x1F1FF, 0x1F1E6, 0x1F170, 0x1F1FF, 0x1D433, 0xFF5A, 0xFB01, 0x2160, 0x00B5, 0x212A, 0x0628, 0x064E,
        0x0915, 0x093C, 0x0D15, 0xD55C, 0x1112, 0x1161, 0x4E2D,
    };

    static Stream<Arguments> inputs() {
        SplittableRandom random = new SplittableRandom(20260925L);
        List<Arguments> inputs = new ArrayList<>(INPUTS);
        for (int i = 0; i < INPUTS; i++) {
            inputs.add(Arguments.of(i, generate(random, i)));
        }
        return inputs.stream();
    }

    private static String generate(SplittableRandom random, int index) {
        int length = index % 7 == 0 ? random.nextInt(MAX_LENGTH + 1) : random.nextInt(24);
        StringBuilder text = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            int codePoint;
            if (random.nextInt(10) == 0) {
                do {
                    codePoint = random.nextInt(0x110000);
                } while (Character.getType(codePoint) == Character.SURROGATE
                        || Character.getType(codePoint) == Character.CONTROL);
            } else {
                codePoint = POOL[random.nextInt(POOL.length)];
            }
            text.appendCodePoint(codePoint);
        }
        return text.toString();
    }

    @ParameterizedTest(name = "input {0}")
    @MethodSource("inputs")
    void everyCandidateObeysTheLaws(int index, String input) {
        List<NormalisedText> candidates = NORMALISER.normalise(input);
        String where = "input " + index + " " + codePointsOf(input);

        assertThat(candidates).as(where).isNotEmpty().hasSizeLessThanOrEqualTo(CAP);
        assertThat(candidates.getFirst().isPrimary()).as(where).isTrue();

        Set<String> seen = new HashSet<>();
        int originalLength = input.codePointCount(0, input.length());
        for (int c = 0; c < candidates.size(); c++) {
            NormalisedText candidate = candidates.get(c);
            String which = where + " candidate " + c;
            assertThat(seen.add(candidate.text())).as("no duplicate: %s", which).isTrue();
            assertThat(candidate.text().codePointCount(0, candidate.text().length()))
                    .as("text matches code points: %s", which)
                    .isEqualTo(candidate.length());
            if (c > 0) {
                assertThat(candidate.length())
                        .as("derived candidates are never empty: %s", which)
                        .isPositive();
                assertThat(candidate.isPrimary())
                        .as("derived candidates record a step: %s", which)
                        .isFalse();
            }
            assertOffsetsValid(candidate, originalLength, which);
            // Compared as code points so that a failure never prints the generated text.
            assertThat(NORMALISER.normalise(candidate.text()).getFirst().codePoints())
                    .as("each candidate is its own primary: %s", which)
                    .containsExactly(candidate.codePoints());
        }
    }

    @ParameterizedTest(name = "input {0}")
    @MethodSource("inputs")
    void theFormsWithEveryStepAppliedAndTheirFirstReadingsAlwaysSurviveTheCap(int index, String input) {
        List<String> candidates =
                NORMALISER.normalise(input).stream().map(NormalisedText::text).toList();
        NormalisedText stripped = Diacritics.strip(CaseFold.ofRaw(input));
        String where = "input " + index + " " + codePointsOf(input);

        assertChainSurvives(candidates, Repeats.collapse(Separators.joined(stripped)), "joined chain: " + where);
        assertChainSurvives(candidates, Repeats.collapse(Separators.flat(stripped)), "flat chain: " + where);
    }

    private static void assertChainSurvives(List<String> candidates, NormalisedText stacked, String where) {
        if (stacked.length() > 0) {
            assertThat(candidates)
                    .as(where)
                    .contains(CaseFold.canonical(stacked).text());
        }
        List<NormalisedText> readings = Leet.readings(stacked, 1);
        if (!readings.isEmpty()) {
            assertThat(candidates)
                    .as("first reading of the %s", where)
                    .contains(CaseFold.canonical(readings.getFirst()).text());
        }
    }

    private static void assertOffsetsValid(NormalisedText candidate, int originalLength, String which) {
        for (int i = 0; i < candidate.length(); i++) {
            int start = candidate.originalStart(i);
            int end = candidate.originalEnd(i);
            assertThat(start).as("start in bounds at %d: %s", i, which).isBetween(0, originalLength - 1);
            assertThat(end).as("end in bounds at %d: %s", i, which).isBetween(start + 1, originalLength);
            if (i > 0) {
                assertThat(start)
                        .as("starts monotone at %d: %s", i, which)
                        .isGreaterThanOrEqualTo(candidate.originalStart(i - 1));
                assertThat(end)
                        .as("ends monotone at %d: %s", i, which)
                        .isGreaterThanOrEqualTo(candidate.originalEnd(i - 1));
            }
        }
    }

    @Test
    void theExactBoundariesOfTheLengthLimitBehave() {
        String hundred = "zz".repeat(50);
        assertThat(NORMALISER.normalise(hundred).getFirst().length()).isEqualTo(100);
        assertThat(NORMALISER.normalise(hundred + "a").getFirst().length()).isEqualTo(101);
        assertThat(NORMALISER.normalise("𝐳".repeat(100)).getFirst().length()).isEqualTo(100);
    }

    private static String codePointsOf(String text) {
        return IntStream.of(text.codePoints().toArray())
                .mapToObj(codePoint -> String.format("U+%04X", codePoint))
                .toList()
                .toString();
    }
}
