package za.co.screenwise.app.screening;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * The body of {@code GET /v1/taxonomy} (docs/design/07-taxonomy.md): what a decision's
 * {@code categories} can name. New constants are additive; clients ignore those they do not know.
 *
 * @param categories every category, in the order decisions list them
 * @param targetGroups every target group
 * @param severities every severity, least serious first
 */
@Schema(description = "The categories, target groups and severities decisions can report.")
record TaxonomyResponse(List<Category> categories, List<TargetGroup> targetGroups, List<Severity> severities) {

    TaxonomyResponse {
        categories = List.copyOf(categories);
        targetGroups = List.copyOf(targetGroups);
        severities = List.copyOf(severities);
    }
}
