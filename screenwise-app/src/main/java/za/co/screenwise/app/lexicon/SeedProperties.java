package za.co.screenwise.app.lexicon;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Start-up seed. Honoured only with the {@code e2e} profile active; see {@link SeedImport}.
 *
 * @param path a data root laid out like {@code data/} (for example a directory holding
 *     {@code examples/}); blank or absent means no seed
 */
@ConfigurationProperties("screenwise.seed")
record SeedProperties(@Nullable String path) {}
