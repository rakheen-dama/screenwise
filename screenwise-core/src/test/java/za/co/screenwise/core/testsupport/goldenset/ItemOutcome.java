package za.co.screenwise.core.testsupport.goldenset;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import za.co.screenwise.core.taxonomy.Category;

/**
 * One item's result, judged. An expected category is <em>met</em> when every expectation for it is
 * satisfied by some finding (same category, the target if given, severity at least the minimum).
 *
 * @param item the golden item
 * @param observed what the screener answered
 */
public record ItemOutcome(GoldenItem item, Observed observed) {

    public ItemOutcome {
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(observed, "observed");
    }

    public boolean verdictMatches() {
        return item.expectedVerdict() == observed.verdict();
    }

    /** Categories the item expected, of which some expectation was not met. */
    public Set<Category> missed() {
        Set<Category> missed = EnumSet.noneOf(Category.class);
        for (ExpectedCategory expected : item.expectedCategories()) {
            if (observed.findings().stream().noneMatch(expected::isMetBy)) {
                missed.add(expected.category());
            }
        }
        return missed;
    }

    /** Categories found that the item did not expect at all. */
    public Set<Category> unexpected() {
        Set<Category> unexpected = EnumSet.noneOf(Category.class);
        for (Finding finding : observed.findings()) {
            unexpected.add(finding.category());
        }
        unexpected.removeAll(expectedCategories());
        return unexpected;
    }

    Set<Category> expectedCategories() {
        Set<Category> expected = EnumSet.noneOf(Category.class);
        for (ExpectedCategory category : item.expectedCategories()) {
            expected.add(category.category());
        }
        return expected;
    }

    /** Returns true when anything about the answer differs from the label. */
    public boolean isMismatch() {
        return !verdictMatches() || !missed().isEmpty() || !unexpected().isEmpty();
    }

    /** {@code id: expected X, got Y; missed [...]; unexpected [...]}. Ids and enum names only. */
    String describe() {
        StringBuilder text = new StringBuilder(item.id())
                .append(": expected ")
                .append(item.expectedVerdict())
                .append(", got ")
                .append(observed.verdict());
        if (!missed().isEmpty()) {
            text.append("; missed ").append(missed());
        }
        if (!unexpected().isEmpty()) {
            text.append("; unexpected ").append(unexpected());
        }
        return text.toString();
    }
}
