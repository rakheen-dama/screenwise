package za.co.screenwise.app.decision;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * One category's score in an API response: the highest score and severity among the signals for
 * that category and target group. What fired stays inside the service; only this summary leaves.
 *
 * <p>A response lists every category a profile checks, which is the whole taxonomy: a profile needs
 * thresholds for every category but RESTRICTED_NAME ({@link za.co.screenwise.core.policy.PolicyProfile}),
 * and rule 1 always checks names. So the list needs no profile, and a decision read back later lists
 * the same categories as the first call did. If a profile can ever leave a category out, the checked
 * set has to be recorded with the decision.
 *
 * @param category the category
 * @param target the target group, absent from the JSON when there is none
 * @param score the highest signal score, in [0, 1]
 * @param severity the most serious signal severity
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CategoryScore(Category category, @Nullable TargetGroup target, double score, Severity severity) {

    // Taxonomy order: category, then no target before any target.
    private static final Comparator<CategoryScore> ORDER = Comparator.comparing(CategoryScore::category)
            .thenComparing(CategoryScore::target, Comparator.nullsFirst(Comparator.naturalOrder()));

    /**
     * Summarises {@code signals} per category and target group, in taxonomy order, with one entry at
     * score 0 and severity NONE, without a target, for each category no signal reached.
     */
    public static List<CategoryScore> from(List<Signal> signals) {
        Map<Key, CategoryScore> byKey = new LinkedHashMap<>();
        EnumSet<Category> fired = EnumSet.noneOf(Category.class);
        for (Signal signal : signals) {
            Key key = new Key(signal.category(), signal.targetGroup().orElse(null));
            byKey.merge(
                    key,
                    new CategoryScore(key.category(), key.target(), signal.score(), signal.severity()),
                    CategoryScore::max);
            fired.add(signal.category());
        }
        for (Category category : EnumSet.complementOf(fired)) {
            byKey.put(new Key(category, null), new CategoryScore(category, null, 0.0, Severity.NONE));
        }
        return byKey.values().stream().sorted(ORDER).toList();
    }

    private static CategoryScore max(CategoryScore a, CategoryScore b) {
        return new CategoryScore(
                a.category,
                a.target,
                Math.max(a.score, b.score),
                a.severity.isAtLeast(b.severity) ? a.severity : b.severity);
    }

    private record Key(Category category, @Nullable TargetGroup target) {}
}
