package za.co.screenwise.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.data.EntryStatus;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.MatchMode;
import za.co.screenwise.core.engine.ScreeningRequest;
import za.co.screenwise.core.engine.ScreeningResult;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.TextType;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.testsupport.SyntheticTokens;

/**
 * Many threads match lexicon terms, in every mode and with allow-phrases, while another thread
 * swaps between two snapshots whose lexicons differ. Every result must carry exactly the signals
 * its own snapshot gives that input alone, so no per-request matching state leaks between threads
 * or snapshots.
 */
class LexiconMatchingConcurrencyTest {

    private static final List<String> INPUTS = List.of(
            "ukuzzrootwa zzbadword lime",
            "the zzb4dword and zzbadword club",
            "prezzslurville zzpre-fixed",
            "zz root",
            "zzbadword lime zzbadword");

    @Test
    void everyResultCarriesItsOwnSnapshotsSignalsWhileSnapshotsSwap() throws Exception {
        EngineSnapshot modes = new SnapshotBuilder(1)
                .lexicon(List.of(
                        entry("LEX-zz-0004", "zzroot", MatchMode.STEM, List.of()),
                        entry("LEX-zz-0002", SyntheticTokens.SLUR, MatchMode.ANYWHERE, List.of()),
                        entry("LEX-zz-0005", "zzpre", MatchMode.PREFIX, List.of()),
                        entry("LEX-zz-0001", SyntheticTokens.BADWORD, MatchMode.WHOLE_WORD, List.of("zzbadword lime"))))
                .build();
        EngineSnapshot plain = new SnapshotBuilder(2)
                .lexicon(List.of(SyntheticTokens.badword()))
                .build();
        Map<Long, Map<String, List<Signal>>> expected = Map.of(1L, signals(modes), 2L, signals(plain));
        ScreeningEngine engine = new ScreeningEngine(modes);
        int screeners = 8;
        int minimumPerScreener = 5_000;
        Set<Long> seen = ConcurrentHashMap.newKeySet();
        List<String> problems = new ArrayList<>();
        AtomicBoolean done = new AtomicBoolean();
        CountDownLatch start = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newFixedThreadPool(screeners + 1)) {
            Future<Integer> swapper = pool.submit(() -> {
                start.await();
                int swaps = 0;
                while (!done.get()) {
                    engine.swap(swaps % 2 == 0 ? plain : modes);
                    swaps++;
                    Thread.onSpinWait();
                }
                return swaps;
            });
            List<Future<List<String>>> workers = new ArrayList<>();
            for (int w = 0; w < screeners; w++) {
                int offset = w;
                workers.add(pool.submit(() -> {
                    List<String> mine = new ArrayList<>();
                    start.await();
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
                    for (int i = 0; (i < minimumPerScreener || seen.size() < 2) && System.nanoTime() < deadline; i++) {
                        String input = INPUTS.get((i + offset) % INPUTS.size());
                        ScreeningResult result = engine.screen(request(input));
                        long version = result.versions().lexicon();
                        seen.add(version);
                        if (!Objects.equals(
                                expected.getOrDefault(version, Map.of()).get(input), result.signals())) {
                            mine.add("lexicon version " + version + " gave other signals for input "
                                    + INPUTS.indexOf(input));
                        }
                    }
                    return mine;
                }));
            }
            start.countDown();
            try {
                for (Future<List<String>> worker : workers) {
                    problems.addAll(worker.get(30, TimeUnit.SECONDS));
                }
            } finally {
                // Stop the swapper even when a worker fails, or closing the pool would wait forever.
                done.set(true);
            }
            assertThat(swapper.get(30, TimeUnit.SECONDS)).isPositive();
        }

        assertThat(problems).as("results that differ from their snapshot's own").isEmpty();
        assertThat(seen).containsExactlyInAnyOrder(1L, 2L);
        assertThat(expected.get(1L))
                .as("the two lexicons must answer differently")
                .isNotEqualTo(expected.get(2L));
    }

    private static Map<String, List<Signal>> signals(EngineSnapshot snapshot) {
        Map<String, List<Signal>> signals = new HashMap<>();
        for (String input : INPUTS) {
            signals.put(input, snapshot.screen(request(input)).signals());
        }
        return signals;
    }

    private static ScreeningRequest request(String text) {
        return new ScreeningRequest(text, TextType.GROUP_NAME, "default");
    }

    private static LexiconEntry entry(String id, String term, MatchMode mode, List<String> allowPhrases) {
        return new LexiconEntry(
                id,
                term,
                List.of(),
                List.of("zu"),
                Category.INSULT,
                Optional.empty(),
                Severity.HIGH,
                mode,
                0,
                allowPhrases,
                EntryStatus.ACTIVE,
                "synthetic fixture",
                "");
    }
}
