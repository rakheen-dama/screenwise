package za.co.screenwise.app.lexicon;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

class LexiconEditorTest {

    private final RecordingStore store = new RecordingStore();
    private final LexiconEditor editor = new LexiconEditor(store, new LexiconConsoleProperties(true));

    private static LexiconEditor.Form form(
            @Nullable String term,
            @Nullable String languages,
            @Nullable String category,
            @Nullable String target,
            @Nullable String severity) {
        return new LexiconEditor.Form(term, languages, category, target, severity);
    }

    @Test
    void aValidTermIsNormalisedAndStoredForTheEditor() {
        LexiconEditor.Added added =
                editor.addAndActivate(form("  ZZNewTerm ", "en, zu|nso", "PROFANITY", "", "HIGH"), "editor");

        assertThat(added).isEqualTo(new LexiconEditor.Added("LEX-en-0001", 9));
        assertThat(store.editors).containsExactly("editor");
        assertThat(store.added)
                .containsExactly(new NewTerm(
                        "zznewterm", List.of("en", "zu", "nso"), Category.PROFANITY, Optional.empty(), Severity.HIGH));
    }

    @Test
    void theLengthCapCountsCodePoints() {
        editor.addAndActivate(form("z".repeat(100), "en", "PROFANITY", null, "HIGH"), "editor");
        // 100 code points, 200 chars.
        editor.addAndActivate(form("\uD83D\uDE00".repeat(100), "en", "PROFANITY", null, "HIGH"), "editor");

        assertThat(store.added).hasSize(2);
        assertThatThrownBy(() -> editor.addAndActivate(
                        form("\uD83D\uDE00".repeat(101), "en", "PROFANITY", null, "HIGH"), "editor"))
                .hasMessage("Term must be at most 100 characters.");
    }

    @Test
    void hateSpeechCarriesItsTargetGroup() {
        editor.addAndActivate(form("zzslur", "en-ZA", "HATE_SPEECH", "RACE", "SEVERE"), "editor");

        assertThat(store.added.getFirst().targetGroup()).contains(TargetGroup.RACE);
    }

    static Stream<Arguments> invalid() {
        return Stream.of(
                Arguments.of(form(null, "en", "PROFANITY", null, "HIGH"), "Term is required."),
                Arguments.of(form("   ", "en", "PROFANITY", null, "HIGH"), "Term is required."),
                Arguments.of(
                        form("z".repeat(101), "en", "PROFANITY", null, "HIGH"), "Term must be at most 100 characters."),
                Arguments.of(
                        form("zz\u0000bad", "en", "PROFANITY", null, "HIGH"),
                        "Term must not contain control characters."),
                Arguments.of(
                        form("zz\u200Bbad", "en", "PROFANITY", null, "HIGH"),
                        "Term must not contain invisible formatting characters."),
                Arguments.of(
                        form("zz\u202Ebad", "en", "PROFANITY", null, "HIGH"),
                        "Term must not contain invisible formatting characters."),
                Arguments.of(form("zzbad", "", "PROFANITY", null, "HIGH"), "Languages are required."),
                Arguments.of(form("zzbad", null, "PROFANITY", null, "HIGH"), "Languages are required."),
                Arguments.of(
                        form("zzbad", "english", "PROFANITY", null, "HIGH"),
                        "Languages must be codes such as en, zu, nso or en-ZA."),
                Arguments.of(
                        form("zzbad", "en-za", "PROFANITY", null, "HIGH"),
                        "Languages must be codes such as en, zu, nso or en-ZA."),
                Arguments.of(form("zzbad", "en", null, null, "HIGH"), "Category is required."),
                Arguments.of(form("zzbad", "en", "zzbadword", null, "HIGH"), "Category is not a known value."),
                Arguments.of(form("zzbad", "en", "PROFANITY", null, ""), "Severity is required."),
                Arguments.of(
                        form("zzbad", "en", "PROFANITY", null, "NONE"),
                        "Severity must be LOW, MEDIUM, HIGH or SEVERE."),
                Arguments.of(
                        form("zzbad", "en", "HATE_SPEECH", " ", "SEVERE"), "Target group is required for HATE_SPEECH."),
                Arguments.of(
                        form("zzbad", "en", "HATE_SPEECH", "ALIENS", "SEVERE"), "Target group is not a known value."));
    }

    @ParameterizedTest
    @MethodSource("invalid")
    void anInvalidFieldIsRejectedNamingTheRuleAndNothingIsStored(LexiconEditor.Form form, String message) {
        assertThatThrownBy(() -> editor.addAndActivate(form, "editor"))
                .isInstanceOf(LexiconEditor.InvalidTerm.class)
                .hasMessage(message);
        assertThat(store.added).isEmpty();
    }

    @Test
    void oneStepActivationIsRefusedUnlessSwitchedOn() {
        LexiconEditor off = new LexiconEditor(store, new LexiconConsoleProperties(false));

        assertThatThrownBy(() -> off.addAndActivate(form("zznewterm", "en", "PROFANITY", null, "HIGH"), "editor"))
                .isInstanceOf(LexiconEditor.InvalidTerm.class)
                .hasMessage(LexiconEditor.SWITCHED_OFF);
        assertThat(store.added).isEmpty();
    }

    @Test
    void formsAndTermsPrintWithoutTheTerm() {
        assertThat(form("zzbadword", "en", "PROFANITY", null, "HIGH").toString())
                .doesNotContain("zzbadword");
        assertThat(LexiconEditor.validate(form("zzbadword", "en", "PROFANITY", null, "HIGH"))
                        .toString())
                .doesNotContain("zzbadword");
        assertThat(new LexiconEditor.Entry("LEX-en-0001", "zzbadword", "PROFANITY", "HIGH", "ACTIVE").toString())
                .doesNotContain("zzbadword");
    }

    @Test
    void onlySevereEntriesAreBlurred() {
        assertThat(new LexiconEditor.Entry("a", "t", "PROFANITY", "SEVERE", "ACTIVE").severe())
                .isTrue();
        assertThat(new LexiconEditor.Entry("a", "t", "PROFANITY", "HIGH", "ACTIVE").severe())
                .isFalse();
    }

    @Test
    void theListComesFromTheStore() {
        assertThat(editor.list()).isEqualTo(store.list());
    }

    private static final class RecordingStore implements LexiconEditStore {

        final List<NewTerm> added = new ArrayList<>();
        final List<String> editors = new ArrayList<>();

        @Override
        public LexiconEditor.Added addAndActivate(NewTerm term, String editor) {
            added.add(term);
            editors.add(editor);
            return new LexiconEditor.Added("LEX-en-0001", 9);
        }

        @Override
        public List<LexiconEditor.Entry> list() {
            return List.of(new LexiconEditor.Entry("LEX-zz-0001", "zzbadword", "PROFANITY", "HIGH", "ACTIVE"));
        }
    }
}
