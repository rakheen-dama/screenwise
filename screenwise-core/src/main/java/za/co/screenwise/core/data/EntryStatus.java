package za.co.screenwise.core.data;

/** Life-cycle of a curated row. Only {@link #ACTIVE} rows reach the engine. */
public enum EntryStatus {
    /** Proposed, not yet approved by two people. Candidate rows are always DRAFT. */
    DRAFT,
    ACTIVE,
    /** No longer used. The row stays so that its id is never reused. */
    RETIRED
}
