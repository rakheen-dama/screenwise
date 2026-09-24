package za.co.screenwise.core.data;

/** How a restricted name matches. See docs/design/08-restricted-names.md. */
public enum RestrictedMatchRule {
    /** The whole text is the name or an alias. */
    EXACT,
    /** The name or an alias appears as a whole word. */
    CONTAINS_WORD,
    /** As {@link #CONTAINS_WORD}, and one of the entry's qualifiers appears too. */
    CONTAINS_WITH_QUALIFIER;

    /** Returns true when an entry with this rule must list qualifiers, and false when it must list none. */
    public boolean needsQualifiers() {
        return this == CONTAINS_WITH_QUALIFIER;
    }
}
