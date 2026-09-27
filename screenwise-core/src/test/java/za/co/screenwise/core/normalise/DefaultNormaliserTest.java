package za.co.screenwise.core.normalise;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import za.co.screenwise.core.testsupport.SyntheticTokens;

class DefaultNormaliserTest {

    private final Normaliser normaliser = new DefaultNormaliser();

    private List<String> candidates(String text) {
        return normaliser.normalise(text).stream().map(NormalisedText::text).toList();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "plain lower case          | zzbadword | zzbadword",
                "upper case                | ZZBADWORD | zzbadword",
                "full-width letters        | ｚｚｂａｄｗｏｒｄ | zzbadword",
                "ligature                  | ﬁne | fine",
                "composed combining mark   | é | é",
                "mathematical bold, non-BMP | 𝐳𝐳 | zz",
                "emoji left alone          | 😀 | 😀",
                "Cyrillic a folded         | zzbаdword | zzbadword",
                "zero-width space removed  | zzbad\u200Bword | zzbadword",
            })
    void theFirstCandidateIsTheCanonicalForm(String description, String input, String expected) {
        assertThat(candidates(input)).as(description).first().isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "Latin marks dropped         | zzrôot ṱ | zzroot t",
                "mark on an Indic letter kept | कि | कि",
                "letter without a decomposition kept | ø | ø",
            })
    void withoutMarksIsTheDiacriticsStepInCanonicalForm(String description, String input, String expected) {
        NormalisedText primary = normaliser.normalise(input).getFirst();

        NormalisedText stripped = normaliser.withoutMarks(primary);

        assertThat(stripped.text()).as(description).isEqualTo(expected);
        assertThat(candidates(input)).as(description).contains(expected);
    }

    @Test
    void withoutMarksHandsBackTextThatHasNone() {
        NormalisedText primary = normaliser.normalise("zzroot").getFirst();

        assertThat(normaliser.withoutMarks(primary)).isSameAs(primary);
    }

    @Test
    void withoutMarksDoesNotDependOnTheCap() {
        NormalisedText primary = new DefaultNormaliser(1).normalise("zzrôot").getFirst();

        assertThat(new DefaultNormaliser(1).withoutMarks(primary).text()).isEqualTo("zzroot");
    }

    @Test
    void caseFoldingIgnoresTheDefaultLocale() {
        Locale saved = Locale.getDefault();
        try {
            // Under a Turkish default, a locale-sensitive lower case drops the dot of İ; ASCII never reaches that code.
            Locale.setDefault(Locale.forLanguageTag("tr"));
            assertThat(candidates("TITLE")).containsExactly("title");
            assertThat(candidates("İ")).containsExactly("i̇", "i");
        } finally {
            Locale.setDefault(saved);
        }
    }

    // --- acceptance: every evasion in the task file reaches the plain term

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "leetspeak              | zzb4dw0rd",
                "spaced-out letters     | z z b a d w o r d",
                "stretched              | zzbaaadword",
                "hyphenated             | zz-bad-word",
                "zero-width space       | zzbad\u200Bword",
                "zero-width joiner      | zzbad\u200Dword",
                "spaced-out inside a name | z z b a d w o r d society",
                "hyphenated inside a name | zz-bad-word society",
                "leet and spaced out    | z z b 4 d w 0 r d",
                "leet with symbols      | zzb@dw0rd",
                "Cyrillic a and a digit | zzbаdw0rd",
                "stretched and leet     | zzbaaadw0rd",
                "diacritic              | zzbádword",
            })
    void everyEvasionYieldsACandidateContainingTheTerm(String description, String input) {
        assertThat(candidates(input))
                .as(description)
                .anySatisfy(candidate -> assertThat(candidate).contains(SyntheticTokens.BADWORD));
    }

    @Test
    void capitalLookAlikesOfIReadAsIAndNotAsL() {
        // A Cyrillic, palochka or Greek capital I inside a term keeps the term's i; the primary itself folds.
        assertThat(candidates("zzm\u0406ld")).first().isEqualTo(SyntheticTokens.MILD);
        assertThat(candidates("ZZM\u04C0LD")).first().isEqualTo(SyntheticTokens.MILD);
        assertThat(candidates("zzm\u0399ld")).first().isEqualTo(SyntheticTokens.MILD);
        // A caseless stroke is ambiguous: the primary keeps the bar and the leet step gives both readings.
        assertThat(candidates("zzm\u01C0ld")).contains(SyntheticTokens.MILD, "zzmlld");
    }

    @Test
    void ambiguousLeetYieldsBothReadings() {
        assertThat(candidates("zzs1ur")).containsExactly("zzs1ur", "zzsiur", "zzslur");
    }

    @Test
    void thePrimaryOfThePlainTermIsUnchangedAndAlone() {
        assertThat(candidates(SyntheticTokens.BADWORD)).containsExactly(SyntheticTokens.BADWORD);
    }

    static Stream<Arguments> fixtureObfuscations() {
        return Stream.of(
                        SyntheticTokens.BADWORD_OBFUSCATIONS.stream()
                                .map(obfuscation -> Arguments.of(obfuscation, SyntheticTokens.BADWORD)),
                        SyntheticTokens.SLUR_OBFUSCATIONS.stream()
                                .map(obfuscation -> Arguments.of(obfuscation, SyntheticTokens.SLUR)),
                        SyntheticTokens.BRAND_OBFUSCATIONS.stream()
                                .map(obfuscation -> Arguments.of(obfuscation, SyntheticTokens.BRAND)))
                .flatMap(arguments -> arguments);
    }

    @ParameterizedTest(name = "{0} yields {1}")
    @MethodSource("fixtureObfuscations")
    void everyFixtureObfuscationYieldsItsToken(String obfuscation, String token) {
        assertThat(candidates(obfuscation)).contains(token);
    }

    // --- the number-only rule

    @Test
    void numberOnlyWordsAreNeverFolded() {
        assertThat(candidates("2024")).containsExactly("2024");
        assertThat(candidates("3 5 7")).containsExactly("3 5 7", "357");
        assertThat(candidates("zzb4d 2024"))
                .containsExactly("zzb4d 2024", "zzbad 2024", "zzb4d2024", "zzbad2o2a", "zzbad2024");
    }

    // --- order, cap and duplicates

    @Test
    void candidatesComeInStepOrderWithThePrimaryFirst() {
        assertThat(candidates("zzb4dw0rd society"))
                .containsExactly("zzb4dw0rd society", "zzbadword society", "zzb4dw0rdsociety", "zzbadwordsociety");
        assertThat(candidates("Riverbank Runners Club"))
                .containsExactly("riverbank runners club", "riverbankrunnersclub");
    }

    @Test
    void theCapBoundsTheCandidatesAndLeavesThePrimaryAlone() {
        String stacked = "zé z b 4 d w 0 r d 1 aaa";
        List<String> unbounded = new DefaultNormaliser(64)
                .normalise(stacked).stream().map(NormalisedText::text).toList();
        List<String> bounded = new DefaultNormaliser(3)
                .normalise(stacked).stream().map(NormalisedText::text).toList();

        assertThat(unbounded).hasSizeGreaterThan(16);
        assertThat(candidates(stacked)).hasSize(16).containsExactlyElementsOf(unbounded.subList(0, 16));
        assertThat(bounded).hasSize(3).containsExactlyElementsOf(unbounded.subList(0, 3));
        assertThat(new DefaultNormaliser(1).normalise(stacked)).hasSize(1);
        assertThat(bounded.getFirst()).isEqualTo(unbounded.getFirst());
    }

    @Test
    void candidatesAreNeverDuplicatedOrEmpty() {
        // Joined and flat agree; every derived form of a lone separator is empty.
        assertThat(candidates("z z")).containsExactly("z z", "zz");
        assertThat(candidates("-")).containsExactly("-");
        assertThat(candidates("\u200B")).containsExactly("");
    }

    @Test
    void theFormWithEveryStepAppliedSurvivesTheCap() {
        // One accented letter typed three times fills the cap with single-step forms; the stacked form must still come.
        String stacked = "zz.b\u00E4\u00E4\u00E4d.w0rd happy society";

        assertThat(candidates(stacked))
                .hasSize(DefaultNormaliser.DEFAULT_MAX_CANDIDATES)
                .contains("zzbadword happy society");
        assertThat(candidates(stacked).get(1)).isEqualTo("zzbadw0rd happy society");
    }

    @Test
    void theCapMustBeAtLeastOne() {
        assertThatThrownBy(() -> new DefaultNormaliser(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void derivedCandidatesRecordTheirSteps() {
        List<NormalisedText> result = normaliser.normalise("z z b 4 d");

        assertThat(result.getFirst().isPrimary()).isTrue();
        NormalisedText folded = result.stream()
                .filter(candidate -> candidate.text().equals("zzbad"))
                .findFirst()
                .orElseThrow();
        assertThat(folded.derivedBy(Step.SEPARATORS)).isTrue();
        assertThat(folded.derivedBy(Step.LEET)).isTrue();
        assertThat(folded.derivedBy(Step.DIACRITICS)).isFalse();
    }

    @Test
    void aFlatCandidateThatEqualsAJoinedOneKeepsTheJoinedIdentity() {
        // The lexicon matcher lets only ANYWHERE entries match inside a flat candidate; spaced-out
        // letters are a deliberate evasion, so their joined reading must not be taken for a flat one.
        List<NormalisedText> result = normaliser.normalise("z z b a d w o r d");

        assertThat(result.stream().filter(candidate -> candidate.text().equals("zzbadword")))
                .singleElement()
                .satisfies(joined -> {
                    assertThat(joined.derivedBy(Step.SEPARATORS)).isTrue();
                    assertThat(joined.derivedBy(Step.FLAT)).isFalse();
                });
        assertThat(normaliser.normalise("zz brand").getLast().derivedBy(Step.FLAT))
                .isTrue();
    }

    // --- offsets

    @Test
    void emptyInputGivesOneEmptyCandidate() {
        List<NormalisedText> result = normaliser.normalise("");

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().text()).isEmpty();
        assertThat(result.getFirst().length()).isZero();
    }

    @Test
    void offsetsMapEachCodePointBackToTheOriginal() {
        // Original code points: Z(0) Z(1) b(2) ﬁ(3) e(4) ́(5) 𝐳(6)
        NormalisedText text =
                normaliser.normalise("ZZb\uFB01e\u0301\uD835\uDC33").getFirst();

        assertThat(text.text()).isEqualTo("zzbfiéz");
        assertThat(text.length()).isEqualTo(7);
        // The ligature expands to two code points that both come from original code point 3.
        assertThat(originalSpan(text, 3)).containsExactly(3, 4);
        assertThat(originalSpan(text, 4)).containsExactly(3, 4);
        // The composed e-acute covers the base and its mark.
        assertThat(originalSpan(text, 5)).containsExactly(4, 6);
        // The supplementary letter is one code point in both.
        assertThat(originalSpan(text, 6)).containsExactly(6, 7);
        assertThat(originalSpan(text, 0)).containsExactly(0, 1);
    }

    @Test
    void aDerivedCandidateMapsBackThroughEveryStep() {
        // z(0) z(1) space(2) b(3) a(4) a(5) a(6) d(7) w(8) 0(9) r(10) d(11): "zzbadword" via join, collapse, leet
        NormalisedText folded = normaliser.normalise("zz baaadw0rd").stream()
                .filter(candidate -> candidate.text().equals("zzbadword"))
                .findFirst()
                .orElseThrow();

        assertThat(originalSpan(folded, 1)).containsExactly(1, 2);
        assertThat(originalSpan(folded, 2)).containsExactly(3, 4);
        assertThat(originalSpan(folded, 3)).containsExactly(4, 7);
        assertThat(originalSpan(folded, 6)).containsExactly(9, 10);
        assertThat(originalSpan(folded, 8)).containsExactly(11, 12);
    }

    @Test
    void codePointsMatchTheText() {
        NormalisedText text = normaliser.normalise("A𝐳b").getFirst();

        assertThat(text.codePointAt(0)).isEqualTo('a');
        assertThat(text.codePointAt(1)).isEqualTo('z');
        assertThat(text.codePointAt(2)).isEqualTo('b');
    }

    @Test
    void offsetsMustCoverEveryCodePoint() {
        assertThatThrownBy(() -> new NormalisedText(new int[] {'a'}, new int[0], new int[] {1}))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NormalisedText(new int[] {'a'}, new int[] {0}, new int[0]))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new NormalisedText(new int[] {'a'}, new int[] {0}, new int[] {1}).toString())
                .isEqualTo("NormalisedText[1 code points]");
    }

    private static int[] originalSpan(NormalisedText text, int index) {
        return new int[] {text.originalStart(index), text.originalEnd(index)};
    }
}
