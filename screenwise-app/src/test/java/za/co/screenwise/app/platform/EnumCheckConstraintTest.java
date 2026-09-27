package za.co.screenwise.app.platform;

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import za.co.screenwise.app.deepreview.DeepReviewOutcome;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.MatchMode;
import za.co.screenwise.core.data.RestrictedListType;
import za.co.screenwise.core.data.RestrictedMatchRule;
import za.co.screenwise.core.data.VocabularyKind;
import za.co.screenwise.core.engine.SignalSource;
import za.co.screenwise.core.engine.TextType;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * Each {@code CHECK (<column> IN (...))} in the migrations allows exactly the constants the code
 * writes. A constant added to an enum without a migration would otherwise pass every unit test and
 * then fail the insert at run time, which for decisions means a dropped batch. The latest definition
 * of a constraint wins, so a migration that replaces one is checked, not the original.
 */
class EnumCheckConstraintTest {

    private static final Path MIGRATIONS = Path.of("src/main/resources/db/migration");

    private static final Pattern IN_CHECK = Pattern.compile(
            "CONSTRAINT\\s+(\\w+)\\s+CHECK\\s*\\(\\s*\\w+\\s+IN\\s*\\(([^)]*)\\)\\s*\\)", Pattern.CASE_INSENSITIVE);

    private static final Map<String, Set<String>> EXPECTED = Map.ofEntries(
            entry("lexicon_entry_category", names(Category.class)),
            entry("lexicon_entry_target_group", names(TargetGroup.class)),
            entry("lexicon_entry_severity", names(Severity.class)),
            entry("lexicon_entry_match_mode", names(MatchMode.class)),
            entry("lexicon_entry_status", names(EntryStatus.class)),
            entry("restricted_name_list_type", names(RestrictedListType.class)),
            entry("restricted_name_match_rule", names(RestrictedMatchRule.class)),
            entry("restricted_name_status", names(EntryStatus.class)),
            entry("benign_vocab_kind", names(VocabularyKind.class)),
            entry("policy_profile_status", names(EntryStatus.class)),
            entry("decision_text_type", names(TextType.class)),
            entry("decision_verdict", names(Verdict.class)),
            entry("decision_signal_source", names(SignalSource.class)),
            entry("decision_signal_category", names(Category.class)),
            entry("decision_signal_target_group", names(TargetGroup.class)),
            entry("decision_signal_severity", names(Severity.class)),
            entry("deep_review_verdict", names(DeepReviewOutcome.Verdict.class)),
            // Package-private in admin; the store writes its names.
            entry("human_review_verdict", names(enumNamed("za.co.screenwise.app.admin.ReviewVerdict"))),
            entry("exemplar_final_verdict", names(enumNamed("za.co.screenwise.app.admin.ReviewVerdict"))),
            // Literals in JdbcDeepReviewRepository (OPEN) and JdbcReviewQueueStore (DONE), not an enum.
            entry("review_queue_item_status", Set.of("OPEN", "DONE")));

    private static Set<String> names(Class<? extends Enum<?>> type) {
        return Arrays.stream(type.getEnumConstants()).map(Enum::name).collect(Collectors.toSet());
    }

    @SuppressWarnings("unchecked") // Checked by isEnum just before the cast.
    private static Class<? extends Enum<?>> enumNamed(String name) {
        try {
            Class<?> type = Class.forName(name);
            assertThat(type.isEnum()).as(name).isTrue();
            return (Class<? extends Enum<?>>) type;
        } catch (ClassNotFoundException e) {
            throw new AssertionError(name + " moved: update this test", e);
        }
    }

    private static Map<String, Set<String>> constraints() throws IOException {
        Map<String, Set<String>> found = new HashMap<>();
        try (Stream<Path> files = Files.list(MIGRATIONS)) {
            for (Path file : files.sorted().toList()) {
                Matcher check = IN_CHECK.matcher(Files.readString(file, StandardCharsets.UTF_8));
                while (check.find()) {
                    found.put(
                            check.group(1),
                            Arrays.stream(check.group(2).split(","))
                                    .map(value -> value.strip().replace("'", ""))
                                    .collect(Collectors.toSet()));
                }
            }
        }
        return found;
    }

    @Test
    void everyInCheckAllowsExactlyTheValuesTheCodeWrites() throws IOException {
        Map<String, Set<String>> constraints = constraints();

        assertThat(constraints.keySet())
                .as("an IN check with no expectation here, or an expectation with no check")
                .containsExactlyInAnyOrderElementsOf(EXPECTED.keySet());
        EXPECTED.forEach((name, values) -> assertThat(constraints.get(name))
                .as("%s: add a migration that replaces the constraint", name)
                .containsExactlyInAnyOrderElementsOf(values));
    }
}
