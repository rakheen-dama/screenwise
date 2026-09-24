package za.co.screenwise.core.taxonomy;

/**
 * What kind of harm a finding describes. The first seven follow Amazon Comprehend's toxicity
 * labels; the last five are South African extensions.
 *
 * <p>Constant names are part of the API and the stored decision record: rename none of them. New
 * categories are additive, and clients ignore categories they do not know. Declaration order
 * follows the design table and carries no meaning.
 *
 * <p>See docs/design/07-taxonomy.md, section 8.1.
 */
public enum Category {
    PROFANITY,
    /** Attacks on a group. Always paired with a {@link TargetGroup}. */
    HATE_SPEECH,
    INSULT,
    HARASSMENT_OR_ABUSE,
    SEXUAL,
    VIOLENCE_OR_THREAT,
    GRAPHIC,
    INCITEMENT_POLITICAL,
    HARMFUL_ACCUSATION,
    CRIMINAL_AFFILIATION,
    SCAM_OR_IMPERSONATION,
    /** Deterministic legal list (docs/design/08-restricted-names.md); never decided by an LLM. */
    RESTRICTED_NAME;

    /** Returns true when a finding in this category is meaningless without a target group. */
    public boolean requiresTargetGroup() {
        return this == HATE_SPEECH;
    }
}
