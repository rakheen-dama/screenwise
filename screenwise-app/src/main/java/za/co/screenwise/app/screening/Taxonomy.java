package za.co.screenwise.app.screening;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * The taxonomy as the API publishes it, built once from the core enums. It changes only with a
 * release, so its entity tag is derived from its content: the same taxonomy has the same tag on
 * every instance and across restarts, and a client can revalidate cheaply.
 */
@Service
class Taxonomy {

    private final TaxonomyResponse body =
            new TaxonomyResponse(List.of(Category.values()), List.of(TargetGroup.values()), List.of(Severity.values()));

    private final String etag = etag(body);

    TaxonomyResponse body() {
        return body;
    }

    /** A strong entity tag, quoted as HTTP wants it. */
    String etag() {
        return etag;
    }

    // One line per list, so moving a constant from one list to another changes the tag too.
    static String etag(TaxonomyResponse body) {
        String content = Stream.of(body.categories(), body.targetGroups(), body.severities())
                .map(list -> list.stream().map(Enum::name).collect(Collectors.joining(",")))
                .collect(Collectors.joining("\n"));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8));
            return "\"" + HexFormat.of().formatHex(digest, 0, 16) + "\"";
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required of every JVM", e);
        }
    }
}
