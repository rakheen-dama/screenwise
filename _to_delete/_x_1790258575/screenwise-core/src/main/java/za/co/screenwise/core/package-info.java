/**
 * Screenwise core: the screening engine.
 *
 * <p>Rules for this module: pure Java, no Spring, no database, no network, no clock or randomness
 * that is not injected. Everything here must be deterministic and safe to call from many threads.
 */
package za.co.screenwise.core;
