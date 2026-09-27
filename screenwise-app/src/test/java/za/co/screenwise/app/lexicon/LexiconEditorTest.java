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
import org.junit.jupiter.params.provider.ValueSource;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

class LexiconEditorTest {

    private final RecordingStore store = new RecordingStore();
    private final LexiconEditor editor = new LexiconEditor(store);

    private static LexiconEditor.Form form(
            @Nullable String term,
            @Nullable String languages,
            @Nullable String category,
            @Nullable String target,
            @Nullable String severity) {
        return new LexiconEditor.Form(term, languages, category, target, severity);
    }

    @Test
    void aValidTermIsNormalisedAndStoredAsADraftForTheEditor() {
        LexiconEditor.Added added = editor.add(form("  ZZNewTerm ", "en, zu|nso", "PROFANITY", "", "HIGH"), "editor");

        // A draft only: no version, nothing live until an approver acts.
        assertThat(added).isEqualTo(new LexiconEditor.Added("LEX-en-0001"));
        assertThat(store.editors).containsExactly("editor");
        assertThat(store.activated).isEmpty();
        assertThat(store.added)
                .containsExactly(new NewTerm(
                        "zznewterm", List.of("en", "zu", "nso"), Category.PROFANITY, Optional.empty(), Severity.HIGH));
    }

    @Test
    void theLengthCapCountsCodePoints() {
        editor.add(form("z".repeat(100), "en", "PROFANITY", null, "HIGH"), "editor");
        // 100 code points, 200 chars.
        editor.add(form("\uD83D\uDE00".repeat(100), "en", "PROFANITY", null, "HIGH"), "editor");

        assertThat(store.added).hasSize(2);
        assertThatThrownBy(
                        () -> editor.add(form("\uD83D\uDE00".repeat(101), "en", "PROFANITY", null, "HIGH"), "editor"))
                .hasMessage("Term must be at most 100 characters.");
    }

    @Test
    void hateSpeechCarriesItsTargetGroup() {
        editor.add(form("zzslur", "en-ZA", "HATE_SPEECH", "RACE", "SEVERE"), "editor");

        assertThat(store.added.getFirst().targetGroup()).contains(TargetGroup.RACE);
    }

    private static final String UNIVERSAL_REFUSED =
            "Terms blocked in every language are added through data/lexicon/all.csv, not the console.";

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
                Arguments.of(form("zzbad", "all", "PROFANITY", null, "HIGH"), UNIVERSAL_REFUSED),
                Arguments.of(form("zzbad", "en all", "PROFANITY", null, "HIGH"), UNIVERSAL_REFUSED),
                Arguments.of(form("zzbad", "all|en", "PROFANITY", null, "HIGH"), UNIVERSAL_REFUSED),
                Arguments.of(form("zzbad", "all-ZA", "PROFANITY", null, "HIGH"), UNIVERSAL_REFUSED),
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
        assertThatThrownBy(() -> editor.add(form, "editor"))
                .isInstanceOf(LexiconEditor.InvalidTerm.class)
                .hasMessage(message);
        assertThat(store.added).isEmpty();
    }

    @Test
    void activationPassesTheIdAndTheApproverToTheStoreAndReturnsTheVersion() {
        LexiconEditor.Activated activated = editor.activate("LEX-en-0001", "approver");

        assertThat(activated).isEqualTo(new LexiconEditor.Activated("LEX-en-0001", 9));
        assertThat(store.activated).containsExactly("LEX-en-0001 by approver");
    }

    @Test
    void theStoresRefusalReachesTheCaller() {
        store.refuse = LexiconEditor.OWN_DRAFT;

        assertThatThrownBy(() -> editor.activate("LEX-en-0001", "editor"))
                .isInstanceOf(LexiconEditor.Refused.class)
                .hasMessage(LexiconEditor.OWN_DRAFT);
    }

    @Test
    void rejectionPassesTheIdAndTheApproverToTheStore() {
        editor.reject("LEX-en-0001", "approver");

        assertThat(store.rejected).containsExactly("LEX-en-0001 by approver");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "LEX-en-0001; drop", "lex-en-0001", "LEX-en-", "RN-0001", "LEX-en-0001/../x"})
    void anIdThatIsNotShapedLikeALexiconIdIsRefusedBeforeTheStoreIsAsked(String id) {
        assertThatThrownBy(() -> editor.activate(id, "approver"))
                .isInstanceOf(LexiconEditor.Refused.class)
                .hasMessage(LexiconEditor.NOT_A_DRAFT);
        assertThatThrownBy(() -> editor.reject(id, "approver"))
                .isInstanceOf(LexiconEditor.Refused.class)
                .hasMessage(LexiconEditor.NOT_A_DRAFT);
        assertThat(store.activated).isEmpty();
        assertThat(store.rejected).isEmpty();
    }

    @Test
    void refusalsCarryNoStackTraceLikeValidationErrors() {
        assertThat(new LexiconEditor.Refused("x").getStackTrace()).isEmpty();
    }

    @Test
    void formsAndTermsPrintWithoutTheTerm() {
        assertThat(form("zzbadword", "en", "PROFANITY", null, "HIGH").toString())
                .doesNotContain("zzbadword");
        assertThat(LexiconEditor.validate(form("zzbadword", "en", "PROFANITY", null, "HIGH"))
                        .toString())
                .doesNotContain("zzbadword");
        assertThat(new LexiconEditor.Entry("LEX-en-0001", "zzbadword", "PROFANITY", "HIGH", "ACTIVE", "editor")
                        .toString())
                .doesNotContain("zzbadword");
    }

    @Test
    void onlySevereEntriesAreBlurred() {
        assertThat(new LexiconEditor.Entry("a", "t", "PROFANITY", "SEVERE", "ACTIVE", null).severe())
                .isTrue();
        assertThat(new LexiconEditor.Entry("a", "t", "PROFANITY", "HIGH", "ACTIVE", null).severe())
                .isFalse();
    }

    @Test
    void theListAndTheDraftsComeFromTheStore() {
        assertThat(editor.list()).isEqualTo(store.list());
        assertThat(editor.drafts()).isEqualTo(store.drafts());
    }

    private static final class RecordingStore implements LexiconEditStore {

        final List<NewTerm> added = new ArrayList<>();
        final List<String> editors = new ArrayList<>();
        final List<String> activated = new ArrayList<>();
        final List<String> rejected = new ArrayList<>();

        @Nullable
        String refuse;

        @Override
        public LexiconEditor.Added add(NewTerm term, String editor) {
            added.add(term);
            editors.add(editor);
            return new LexiconEditor.Added("LEX-en-0001");
        }

        @Override
        public LexiconEditor.Activated activate(String id, String approver) {
            if (refuse != null) {
                throw new LexiconEditor.Refused(refuse);
            }
            activated.add(id + " by " + approver);
            return new LexiconEditor.Activated(id, 9);
        }

        @Override
        public void reject(String id, String approver) {
            rejected.add(id + " by " + approver);
        }

        @Override
        public List<LexiconEditor.Entry> list() {
            return List.of(new LexiconEditor.Entry("LEX-zz-0001", "zzbadword", "PROFANITY", "HIGH", "ACTIVE", null));
        }

        @Override
        public List<LexiconEditor.Entry> drafts() {
            return List.of(new LexiconEditor.Entry("LEX-zz-0003", "zzdraft", "PROFANITY", "LOW", "DRAFT", "editor"));
        }
    }
}
