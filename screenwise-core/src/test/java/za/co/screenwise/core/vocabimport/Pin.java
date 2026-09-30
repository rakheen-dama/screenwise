package za.co.screenwise.core.vocabimport;

import java.net.URI;
import java.time.LocalDate;
import java.util.regex.Pattern;

/**
 * One pinned download: where it comes from, the SHA-256 of the exact bytes an import used, and the
 * day they were fetched. The same pin always yields the same input, so the same output.
 *
 * @param id the name the importers ask for, such as {@code geonames-za}
 * @param url an https URL
 * @param sha256 lower-case hex SHA-256 of the file
 * @param retrieved the day the pinned file was downloaded
 */
record Pin(String id, URI url, String sha256, LocalDate retrieved) {

    private static final Pattern ID = Pattern.compile("[a-z0-9]+(?:[-_][a-z0-9]+)*");
    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");

    Pin {
        if (!ID.matcher(id).matches()) {
            throw new IllegalArgumentException("pin id must be lower-case words joined by hyphens or underscores");
        }
        if (!"https".equals(url.getScheme())) {
            throw new IllegalArgumentException("pin " + id + " must use an https URL");
        }
        if (!SHA256.matcher(sha256).matches()) {
            throw new IllegalArgumentException("pin " + id + " needs a lower-case hex SHA-256");
        }
    }

    /** The first twelve hex digits: enough to name the version in a file header. */
    String shortSha() {
        return sha256.substring(0, 12);
    }
}
