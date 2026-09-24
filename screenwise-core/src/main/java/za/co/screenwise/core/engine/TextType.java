package za.co.screenwise.core.engine;

/**
 * The kind of text being screened. Only group names exist today; more types (display names,
 * descriptions, messages) are additive. Length limits per type are enforced at the API.
 *
 * <p>Constant names are part of the API: rename none of them. See docs/design/01-scope-requirements.md.
 */
public enum TextType {
    /** Free-text group name, up to 100 characters. */
    GROUP_NAME
}
