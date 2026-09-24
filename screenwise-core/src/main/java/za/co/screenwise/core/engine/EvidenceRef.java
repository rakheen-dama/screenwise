package za.co.screenwise.core.engine;

/**
 * Points at what produced a {@link Signal}: a lexicon entry id, a restricted-name id or a model
 * version. It never holds the matched text. Full evidence is for the admin console only; API
 * responses carry reason codes instead (docs/design/03-api.md).
 *
 * @param id opaque identifier, never blank
 */
public record EvidenceRef(String id) {

    public EvidenceRef {
        Checks.nonBlank(id, "id");
    }
}
