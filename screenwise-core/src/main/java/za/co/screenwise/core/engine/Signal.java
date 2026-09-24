package za.co.screenwise.core.engine;

import java.util.Objects;
import java.util.Optional;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * One finding from one Tier 1 stage. Signals are evidence, not decisions: only a policy profile
 * turns them into a {@link Verdict} (ADR 0002).
 *
 * <p>{@code targetGroup} is an {@link Optional} component even though the coding standard keeps
 * {@code Optional} to return values: the accessor is the return value, and a nullable component
 * would be worse. Use the five-argument constructor when there is no target group.
 *
 * @param source the stage that produced it
 * @param category what kind of harm it describes
 * @param targetGroup who it is aimed at; required for {@link Category#HATE_SPEECH}, allowed for any
 *     other category
 * @param severity how serious the matched item is; {@link Severity#NONE} for a checked but clean category
 * @param score calibrated score in [0, 1]; {@code -0.0} is stored as {@code 0.0}
 * @param evidence what fired, by id
 */
public record Signal(
        SignalSource source,
        Category category,
        Optional<TargetGroup> targetGroup,
        Severity severity,
        double score,
        EvidenceRef evidence) {

    /**
     * Validates the components.
     *
     * @throws NullPointerException if any component is null
     * @throws IllegalArgumentException if the score is outside [0, 1] or NaN, or a category that
     *     requires a target group has none
     */
    public Signal {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(targetGroup, "targetGroup");
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(evidence, "evidence");
        score = Checks.unitInterval(score, "score");
        if (category.requiresTargetGroup() && targetGroup.isEmpty()) {
            throw new IllegalArgumentException(category + " requires a target group");
        }
    }

    /** A signal without a target group. */
    public Signal(SignalSource source, Category category, Severity severity, double score, EvidenceRef evidence) {
        this(source, category, Optional.empty(), severity, score, evidence);
    }
}
