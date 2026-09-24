package za.co.screenwise.core.taxonomy;

/**
 * The group a hateful finding is aimed at. The constants follow the protected grounds in South
 * African hate-speech law so that reports line up with legal categories.
 *
 * <p>Required for {@link Category#HATE_SPEECH}; other categories may carry one where it adds
 * meaning, for example {@link #GENDER} on a gender-based violence threat. Constant names are part of
 * the API and the stored decision record: rename none of them.
 *
 * <p>See docs/design/07-taxonomy.md, section 8.2.
 */
public enum TargetGroup {
    RACE,
    NATIONALITY,
    ETHNICITY,
    RELIGION,
    SEXUAL_ORIENTATION_GENDER_IDENTITY,
    GENDER,
    DISABILITY,
    /** Kept apart from {@link #DISABILITY} because of targeted violence in the region. */
    ALBINISM,
    HIV_STATUS
}
