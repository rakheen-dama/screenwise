package za.co.screenwise.core.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class GroupNameCorpusTest {

    private static final List<String> CORPUS = GroupNameCorpus.generate(4_096, 38);

    @Test
    void theSameSeedGivesTheSameNamesAndAnotherSeedOthers() {
        assertThat(GroupNameCorpus.generate(4_096, 38)).isEqualTo(CORPUS);
        assertThat(GroupNameCorpus.generate(4_096, 39)).isNotEqualTo(CORPUS);
    }

    @Test
    void everyNameFitsTheGroupNameLimitAndHasText() {
        assertThat(CORPUS).hasSize(4_096).allSatisfy(name -> {
            assertThat(name).as("name %s", name).isNotBlank().isEqualTo(name.strip());
            assertThat(name.codePointCount(0, name.length()))
                    .as("name %s", name)
                    .isBetween(1, 100);
        });
    }

    @Test
    void namesAreMostlyDistinctSoACacheCannotAnswerThem() {
        assertThat(new HashSet<>(CORPUS)).hasSizeGreaterThan(CORPUS.size() * 99 / 100);
    }

    @Test
    void namesVaryInLengthLikeGroupNames() {
        int[] words = CORPUS.stream().mapToInt(name -> name.split(" ").length).toArray();
        assertThat(words).contains(1, 2, 3, 4, 5, 6);
    }
}
