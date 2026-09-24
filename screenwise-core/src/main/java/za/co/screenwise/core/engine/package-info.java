/**
 * The engine's value types: what goes in ({@link za.co.screenwise.core.engine.ScreeningRequest}),
 * what the Tier 1 stages produce ({@link za.co.screenwise.core.engine.Signal}), and what comes out
 * ({@link za.co.screenwise.core.engine.ScreeningResult}).
 *
 * <p>All types are immutable and validate themselves on construction, so an instance that exists is
 * valid. Nulls are rejected with {@link java.lang.NullPointerException}, naming the field for a
 * null component; bad values with {@link java.lang.IllegalArgumentException}. No message ever
 * contains screened text.
 *
 * <p>Signals are separate from verdicts (ADR 0002): nothing here decides anything.
 */
@NullMarked
package za.co.screenwise.core.engine;

import org.jspecify.annotations.NullMarked;
