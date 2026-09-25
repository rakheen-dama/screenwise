/**
 * The formats of the human-curated files under {@code data/}, and the loaders that read them.
 *
 * <p>Loaders read from a {@link java.io.Reader} and never touch the file system. Each has two entry
 * points: {@code parse}, which returns every valid row together with every {@link
 * za.co.screenwise.core.data.DataProblem} found, and {@code load}, which the engine uses: it throws
 * {@link za.co.screenwise.core.data.DataValidationException} on any problem and returns only rows
 * whose status is {@link za.co.screenwise.core.data.EntryStatus#ACTIVE}.
 *
 * <p>The files hold offensive terms and legally sensitive names. No problem message, exception
 * message or {@code toString} in this package ever contains a field value; problems name the file,
 * line, entry id, column and rule. See docs/standards/sensitive-content.md and data/README.md.
 */
@NullMarked
package za.co.screenwise.core.data;

import org.jspecify.annotations.NullMarked;
