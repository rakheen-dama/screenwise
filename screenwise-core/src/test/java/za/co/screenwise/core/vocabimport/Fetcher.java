package za.co.screenwise.core.vocabimport;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Gets the file a {@link Pin} names: from the cache when a copy with the pinned hash is there,
 * otherwise by downloading it, and refuses bytes whose SHA-256 differs from the pin. Cached files
 * live at {@code <cache>/<id>/<sha256>}, outside the repository.
 */
final class Fetcher {

    /** Writes the body served at a URL to a file. */
    @FunctionalInterface
    interface Downloader {
        void download(URI url, Path target) throws IOException;
    }

    private final Path cache;
    private final Downloader downloader;

    Fetcher(Path cache, Downloader downloader) {
        this.cache = cache;
        this.downloader = downloader;
    }

    /** The product name every request carries; no person, account or repository. */
    static final String PRODUCT = "ScreenwiseVocabularyImport/1.0";

    /**
     * The User-Agent: the product, and the contact the person running the import chose to give
     * (some services, Wikidata's among them, ask for one), taken from the environment and never
     * committed.
     *
     * @throws IllegalArgumentException if the contact holds a control character, which would break the header
     */
    static String userAgent(Optional<String> contact) {
        Optional<String> given = contact.map(String::strip).filter(value -> !value.isEmpty());
        if (given.isPresent() && given.get().chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("SCREENWISE_VOCAB_CONTACT must be one line of printable text");
        }
        return given.map(value -> PRODUCT + " (" + value + ")").orElse(PRODUCT);
    }

    /** Over https, following redirects, as the importer and not as a browser. */
    static Fetcher overHttps(Path cache, Optional<String> contact) {
        String userAgent = userAgent(contact);
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(30))
                .build();
        return new Fetcher(cache, (url, target) -> {
            HttpRequest request = HttpRequest.newBuilder(url)
                    .timeout(Duration.ofMinutes(30))
                    .header("User-Agent", userAgent)
                    .GET()
                    .build();
            try {
                HttpResponse<Path> response = client.send(request, HttpResponse.BodyHandlers.ofFile(target));
                if (response.statusCode() != 200) {
                    throw new IOException("HTTP " + response.statusCode() + " from " + url);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("interrupted while downloading " + url, e);
            }
        });
    }

    /**
     * The pinned file.
     *
     * @throws IllegalStateException if what is served now is not the pinned file
     */
    Path fetch(Pin pin) throws IOException {
        Path target = cache.resolve(pin.id()).resolve(pin.sha256());
        if (Files.isRegularFile(target) && sha256(target).equals(pin.sha256())) {
            return target;
        }
        Path downloaded = download(pin);
        String actual = sha256(downloaded);
        if (!actual.equals(pin.sha256())) {
            Files.delete(downloaded);
            throw new IllegalStateException("pin " + pin.id() + ": " + pin.url() + " now serves SHA-256 " + actual
                    + ", not the pinned " + pin.sha256()
                    + ". The source changed upstream; run the import with --refresh to pin the new file.");
        }
        Files.move(downloaded, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        return target;
    }

    /** Downloads what is served now, caches it, and returns the pin for it, retrieved on {@code today}. */
    Pin refresh(Pin pin, LocalDate today) throws IOException {
        Path downloaded = download(pin);
        Pin refreshed = new Pin(pin.id(), pin.url(), sha256(downloaded), today);
        Files.move(
                downloaded,
                cache.resolve(pin.id()).resolve(refreshed.sha256()),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE);
        return refreshed;
    }

    private Path download(Pin pin) throws IOException {
        Path directory = Files.createDirectories(cache.resolve(pin.id()));
        Path partial = Files.createTempFile(directory, "download-", ".part");
        try {
            downloader.download(pin.url(), partial);
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(partial);
            throw e;
        }
        return partial;
    }

    static String sha256(Path file) throws IOException {
        MessageDigest digest = sha256();
        try (InputStream in = new DigestInputStream(Files.newInputStream(file), digest)) {
            in.transferTo(OutputStream.nullOutputStream());
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    static String sha256(byte[] bytes) {
        return HexFormat.of().formatHex(sha256().digest(bytes));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("every JDK has SHA-256", e);
        }
    }
}
