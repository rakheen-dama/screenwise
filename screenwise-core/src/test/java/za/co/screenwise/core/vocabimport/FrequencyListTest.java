package za.co.screenwise.core.vocabimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class FrequencyListTest {

    private static FrequencyList counted(String... lines) {
        FrequencyList list = new FrequencyList();
        for (String line : lines) {
            list.add(line);
        }
        return list;
    }

    @Test
    void keepsTokensSeenAtLeastTheMinimumNumberOfTimes() {
        FrequencyList list = counted("club club club", "society society", "stokvel");

        assertThat(list.select(new FrequencyList.Cutoff(2, 100))).containsExactlyInAnyOrder("club", "society");
        assertThat(list.total()).isEqualTo(6);
        assertThat(list.distinct()).isEqualTo(3);
    }

    @Test
    void keepsTheMostFrequentAndBreaksTiesByTheTokenSoTheChoiceIsStable() {
        FrequencyList list = counted("club club club", "burial burial", "society society", "stokvel");

        assertThat(list.select(new FrequencyList.Cutoff(1, 2))).containsExactly("club", "burial");
    }

    @Test
    void countsTokensAsTheEngineReadsThem() {
        FrequencyList list = counted("Club, CLUB! club. 2024 2024 🔥🔥");

        assertThat(list.select(new FrequencyList.Cutoff(3, 10))).containsExactly("club");
        assertThat(list.total()).isEqualTo(3);
    }

    @Test
    void describesTheCutOffAndWhatItWasAppliedTo() {
        assertThat(new FrequencyList.Cutoff(3, 50_000).describe(counted("club club stokvel")))
                .isEqualTo("cut-off: tokens seen at least 3 times, at most the 50000 most frequent;"
                        + " 3 tokens counted, 2 distinct");
    }

    @Test
    void refusesACutOffThatKeepsNothingOrEverything() {
        assertThatThrownBy(() -> new FrequencyList.Cutoff(0, 10)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FrequencyList.Cutoff(1, 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
