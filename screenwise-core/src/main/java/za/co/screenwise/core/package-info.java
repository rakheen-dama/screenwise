/**
 * Screenwise core: the screening engine.
 *
 * <p>This package wires the stages together: {@link za.co.screenwise.core.ScreeningEngine} serves an
 * immutable {@link za.co.screenwise.core.EngineSnapshot} built by {@link
 * za.co.screenwise.core.SnapshotBuilder}. The stages ({@code normalise}, {@code match}, {@code vocab},
 * {@code policy}) depend on the contract types in {@code engine} and never on this package.
 *
 * <p>Rules for this module: pure Java, no Spring, no database, no network, no clock or randomness
 * that is not injected. Everything here must be deterministic and safe to call from many threads.
 */
@NullMarked
package za.co.screenwise.core;

import org.jspecify.annotations.NullMarked;
