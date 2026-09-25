/**
 * Deep review, the optional second call (docs/design/06-deep-review.md, ADR 0005): an LLM looks at a
 * REVIEW decision, and whatever it cannot settle goes to the human queue. Providers sit behind
 * {@link za.co.screenwise.app.deepreview.DeepReviewProvider}; until Phase 2 the only one is a
 * deterministic fake for the {@code e2e} profile. Failure of the tier degrades to ESCALATED, never
 * to ALLOW.
 */
@NullMarked
package za.co.screenwise.app.deepreview;

import org.jspecify.annotations.NullMarked;
