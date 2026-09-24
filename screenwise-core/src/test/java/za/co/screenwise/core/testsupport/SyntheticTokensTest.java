package za.co.screenwise.core.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

class SyntheticTokensTest {

    @Test
    void everyTokenIsVisiblySynthetic() {
        assertThat(List.of(SyntheticTokens.BADWORD, SyntheticTokens.SLUR, SyntheticTokens.MILD, SyntheticTokens.BRAND))
                .allMatch(token -> token.startsWith("zz"))
                .doesNotHaveDuplicates();
    }

    @Test
    void obfuscationsDifferFromTheirTokenAndFromEachOther() {
        assertThat(SyntheticTokens.BADWORD_OBFUSCATIONS)
                .doesNotContain(SyntheticTokens.BADWORD)
                .doesNotHaveDuplicates();
        assertThat(SyntheticTokens.SLUR_OBFUSCATIONS)
                .doesNotContain(SyntheticTokens.SLUR)
                .doesNotHaveDuplicates();
        assertThat(SyntheticTokens.BRAND_OBFUSCATIONS)
                .doesNotContain(SyntheticTokens.BRAND)
                .doesNotHaveDuplicates();
    }

    @Test
    void innocentWordsContainTheTokenWithoutBeingIt() {
        assertThat(SyntheticTokens.INNOCENT_CONTAINING_BADWORD)
                .allMatch(word -> word.contains(SyntheticTokens.BADWORD) && !word.equals(SyntheticTokens.BADWORD));
    }

    @Test
    void factoriesBuildTheExpectedEntries() {
        assertThat(Stream.of(SyntheticTokens.badword(), SyntheticTokens.slur(), SyntheticTokens.mild()))
                .extracting(entry -> entry.term() + ":" + entry.severity())
                .containsExactly("zzbadword:HIGH", "zzslur:SEVERE", "zzmild:LOW");
        assertThat(SyntheticTokens.slur().targetGroup()).contains(TargetGroup.RACE);
        assertThat(SyntheticTokens.lexiconEntry("LEX-zz-9", "zzx", Category.INSULT, Severity.MEDIUM)
                        .targetGroup())
                .isEmpty();
        assertThat(SyntheticTokens.brand().name()).isEqualTo(SyntheticTokens.BRAND);
    }
}
