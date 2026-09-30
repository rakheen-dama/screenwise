package za.co.screenwise.app.screening;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /v1/taxonomy}. Spring answers 304 when {@code If-None-Match} names the current tag.
 * {@code no-cache} lets a client store the body but makes it revalidate; without it the API's
 * default {@code no-store} would make the tag pointless.
 */
@RestController
class TaxonomyController {

    private final Taxonomy taxonomy;

    TaxonomyController(Taxonomy taxonomy) {
        this.taxonomy = taxonomy;
    }

    @GetMapping(path = "/v1/taxonomy", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<TaxonomyResponse> taxonomy() {
        return ResponseEntity.ok()
                .eTag(taxonomy.etag())
                .cacheControl(CacheControl.noCache())
                .body(taxonomy.body());
    }
}
