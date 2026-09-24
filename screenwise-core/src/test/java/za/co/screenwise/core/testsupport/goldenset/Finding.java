package za.co.screenwise.core.testsupport.goldenset;

import java.util.Objects;
import java.util.Optional;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * A category a screener reported, as the harness sees it: from an engine signal or from a
 * {@code categories} entry of the API response.
 *
 * @param category what was found
 * @param target at whom, when known
 * @param severity how serious; never {@link Severity#NONE}, which means "checked, clean" and is not a finding
 */
public record Finding(Category category, Optional<TargetGroup> target, Severity severity) {

    public Finding {
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(severity, "severity");
        if (severity == Severity.NONE) {
            throw new IllegalArgumentException("a finding has a severity above NONE");
        }
    }
}
