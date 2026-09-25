/**
 * Screening: the engine the first call runs on, and keeping its snapshot fresh. The snapshot is
 * built at start-up and rebuilt off the request threads when the lexicon version changes, found by
 * {@code LISTEN/NOTIFY} or a fallback poll (ADR 0003). Exposes the core {@code ScreeningEngine} bean.
 */
@NullMarked
package za.co.screenwise.app.screening;

import org.jspecify.annotations.NullMarked;
