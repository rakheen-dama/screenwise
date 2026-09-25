/**
 * Turns signals into a verdict (docs/design/09-policy-profiles.md, ADR 0002). Only this package
 * decides ALLOW, BLOCK or REVIEW; every other stage produces evidence.
 */
@NullMarked
package za.co.screenwise.core.policy;

import org.jspecify.annotations.NullMarked;
