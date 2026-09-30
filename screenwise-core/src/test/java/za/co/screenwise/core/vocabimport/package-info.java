/**
 * Benign-vocabulary importers (T-044): one {@link za.co.screenwise.core.vocabimport.VocabularySource}
 * per source approved in {@code data/benign-vocab/SOURCES.md}, turning a pinned download into
 * {@code data/benign-vocab/} files. They reuse the engine's token rule and the validator's lexicon
 * rule, so an imported file cannot disagree with validation. Run through {@code scripts/vocab/},
 * never in {@code verify}; the tests of this package run on small checked-in samples, offline.
 */
@NullMarked
package za.co.screenwise.core.vocabimport;

import org.jspecify.annotations.NullMarked;
