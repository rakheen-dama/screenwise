/**
 * Turns raw input into normalised candidates for matching (docs/design/04-tier1-pipeline.md,
 * section 5.1). Every candidate keeps a map back to the original text's code points, so a match
 * can be reported against what the client sent.
 */
@NullMarked
package za.co.screenwise.core.normalise;

import org.jspecify.annotations.NullMarked;
