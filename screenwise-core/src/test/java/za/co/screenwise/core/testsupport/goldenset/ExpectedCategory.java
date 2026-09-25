package za.co.screenwise.core.testsupport.goldenset;

import java.util.Objects;
import java.util.Optional;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * A category an item is expected to trigger.
 *
 * @param category the expected category
 * @param target the expected target group; when present, a finding must carry the same one
 * @param minSeverity the least severe finding that counts; {@link Severity#LOW} when absent
 */
public record ExpectedCategory(Category category, Optional<TargetGroup> target, Optional<Severity> minSeverity) {

    public ExpectedCategory {
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(minSeverity, "minSeverity");
    }

    /** Returns true when {@code finding} satisfies this expectation. */
    public boolean isMetBy(Finding finding) {
        return finding.category() == category
                && (target.isEmpty() || target.equals(finding.target()))
                && finding.severity().isAtLeast(minSeverity.orElse(Severity.LOW));
    }
}
