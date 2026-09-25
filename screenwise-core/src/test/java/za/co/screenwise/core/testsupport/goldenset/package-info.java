/**
 * The golden-set harness: the JSONL item format ({@link GoldenSetLoader}), a run of items through
 * any screener ({@link GoldenSetHarness}), metrics by category and language, the committed baseline
 * and the reports. Output names items by id only; item text and notes are never printed.
 *
 * <p>See data/golden-set/README.md and docs/design/12-measurement.md.
 */
@NullMarked
package za.co.screenwise.core.testsupport.goldenset;

import org.jspecify.annotations.NullMarked;
