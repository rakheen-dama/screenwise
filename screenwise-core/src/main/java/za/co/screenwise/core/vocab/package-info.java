/**
 * Benign-vocabulary coverage (docs/design/04-tier1-pipeline.md, section 5.3): how much of the input
 * the system recognises as fine. Coverage is not a {@link za.co.screenwise.core.engine.Signal}, since
 * it has no category; it travels beside the signals as the engine's uncertainty measure.
 */
@NullMarked
package za.co.screenwise.core.vocab;

import org.jspecify.annotations.NullMarked;
