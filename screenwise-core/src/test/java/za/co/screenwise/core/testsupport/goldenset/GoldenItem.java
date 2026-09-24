package za.co.screenwise.core.testsupport.goldenset;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import za.co.screenwise.core.engine.ScreeningRequest;
import za.co.screenwise.core.engine.TextType;
import za.co.screenwise.core.engine.Verdict;

/**
 * One labelled golden-set item (data/golden-set/README.md). {@link #toString()} shows the id only:
 * item text and notes are sensitive and never printed.
 *
 * @param id stable id, {@code GS-[<SET>-]<number>}
 * @param text the text to screen, possibly empty
 * @param textType what kind of text it is
 * @param profile the policy profile the expectation holds under
 * @param expectedVerdict the verdict a correct screener returns
 * @param expectedCategories the categories it must find, at most one entry per category
 * @param languages printable language tags, possibly none
 * @param tags why the item is in the set
 * @param note context for curators, possibly empty; never printed
 */
public record GoldenItem(
        String id,
        String text,
        TextType textType,
        String profile,
        Verdict expectedVerdict,
        List<ExpectedCategory> expectedCategories,
        List<String> languages,
        Set<GoldenTag> tags,
        String note) {

    public GoldenItem {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(textType, "textType");
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(expectedVerdict, "expectedVerdict");
        expectedCategories = List.copyOf(expectedCategories);
        languages = List.copyOf(languages);
        tags = Set.copyOf(tags);
        Objects.requireNonNull(note, "note");
    }

    /** The request a screener gets for this item. Languages are labels, not a locale hint. */
    public ScreeningRequest request() {
        return new ScreeningRequest(text, textType, profile);
    }

    @Override
    public String toString() {
        return "GoldenItem[id=" + id + "]";
    }
}
