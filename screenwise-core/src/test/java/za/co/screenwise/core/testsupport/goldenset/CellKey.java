package za.co.screenwise.core.testsupport.goldenset;

import java.util.Objects;
import za.co.screenwise.core.data.LanguageTag;
import za.co.screenwise.core.taxonomy.Category;

/**
 * One row of the metrics: a category (or {@link #ALL}) in a language (or {@link #ALL}). Both parts
 * are printable by construction.
 *
 * @param subject a {@link Category} name, or {@code ALL}
 * @param language a printable language tag, or {@code ALL}
 */
public record CellKey(String subject, String language) implements Comparable<CellKey> {

    public static final String ALL = "ALL";

    public CellKey {
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(language, "language");
        if (!isSubject(subject)) {
            throw new IllegalArgumentException("subject must be ALL or a category name");
        }
        if (!isLanguage(language)) {
            throw new IllegalArgumentException("language must be ALL or a printable language tag");
        }
    }

    /** Returns true for the row that sums over every category. */
    public boolean isAllCategories() {
        return subject.equals(ALL);
    }

    static boolean isSubject(String subject) {
        if (subject.equals(ALL)) {
            return true;
        }
        for (Category category : Category.values()) {
            if (category.name().equals(subject)) {
                return true;
            }
        }
        return false;
    }

    static boolean isLanguage(String language) {
        return language.equals(ALL) || LanguageTag.isPrintable(language);
    }

    /** ALL first, then categories in taxonomy order; within that, language ALL first, then alphabetical. */
    @Override
    public int compareTo(CellKey other) {
        if (isAllCategories() != other.isAllCategories()) {
            return isAllCategories() ? -1 : 1;
        }
        if (!isAllCategories()) {
            int bySubject = Category.valueOf(subject).compareTo(Category.valueOf(other.subject));
            if (bySubject != 0) {
                return bySubject;
            }
        }
        if (language.equals(ALL) || other.language.equals(ALL)) {
            return Boolean.compare(!language.equals(ALL), !other.language.equals(ALL));
        }
        return language.compareTo(other.language);
    }
}
