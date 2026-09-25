/**
 * Deterministic matching of normalised candidates against the lexicon and the restricted-name list
 * (docs/design/04-tier1-pipeline.md, section 5.2, and 08-restricted-names.md). Matchers are built
 * once per snapshot and are immutable and thread-safe. A match refers to its entry by id and to the
 * input by code-point span; it never copies matched text into anything a client sees.
 */
@NullMarked
package za.co.screenwise.core.match;

import org.jspecify.annotations.NullMarked;
