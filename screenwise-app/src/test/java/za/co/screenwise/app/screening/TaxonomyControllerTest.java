package za.co.screenwise.app.screening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import za.co.screenwise.app.platform.StandaloneMvc;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

class TaxonomyControllerTest {

    private final Taxonomy taxonomy = new Taxonomy();
    private final MockMvc mvc = StandaloneMvc.of(new TaxonomyController(taxonomy));

    @Test
    void listsEveryCategoryTargetGroupAndSeverityInOrderWithATagToRevalidate() throws Exception {
        mvc.perform(get("/v1/taxonomy"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categories", contains(names(Category.values()))))
                .andExpect(jsonPath("$.targetGroups", contains(names(TargetGroup.values()))))
                .andExpect(jsonPath("$.severities", contains(names(Severity.values()))))
                .andExpect(header().string("ETag", taxonomy.etag()))
                .andExpect(header().string("Cache-Control", "no-cache"));
    }

    @Test
    void theCurrentTagIs304WithoutABody() throws Exception {
        mvc.perform(get("/v1/taxonomy").header("If-None-Match", taxonomy.etag()))
                .andExpect(status().isNotModified())
                .andExpect(header().string("ETag", taxonomy.etag()))
                .andExpect(content().string(""));
    }

    @Test
    void aStaleTagGetsTheBody() throws Exception {
        mvc.perform(get("/v1/taxonomy").header("If-None-Match", "\"stale\""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.severities[0]").value("NONE"));
    }

    @Test
    void headAnswersLikeGet() throws Exception {
        mvc.perform(head("/v1/taxonomy").header("If-None-Match", taxonomy.etag()))
                .andExpect(status().isNotModified());
    }

    @Test
    void theTagIsQuotedStableAndFollowsTheContent() {
        TaxonomyResponse body = taxonomy.body();
        TaxonomyResponse fewer = new TaxonomyResponse(
                body.categories().subList(0, body.categories().size() - 1), body.targetGroups(), body.severities());

        assertThat(taxonomy.etag()).matches("\"[0-9a-f]{32}\"");
        assertThat(new Taxonomy().etag()).isEqualTo(taxonomy.etag());
        assertThat(Taxonomy.etag(fewer)).isNotEqualTo(taxonomy.etag());
    }

    private static String[] names(Enum<?>[] constants) {
        return Arrays.stream(constants).map(Enum::name).toArray(String[]::new);
    }
}
