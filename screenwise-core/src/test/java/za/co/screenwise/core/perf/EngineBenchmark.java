package za.co.screenwise.core.perf;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;
import za.co.screenwise.core.EngineSnapshot;
import za.co.screenwise.core.engine.ScreeningRequest;
import za.co.screenwise.core.engine.ScreeningResult;
import za.co.screenwise.core.engine.TextType;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.policy.PolicyDecision;
import za.co.screenwise.core.policy.PolicyInput;
import za.co.screenwise.core.policy.PolicyProfile;
import za.co.screenwise.core.testsupport.GroupNameCorpus;
import za.co.screenwise.core.testsupport.ReferenceData;
import za.co.screenwise.core.vocab.Coverage;

/**
 * Latency of each Tier 1 stage and of the whole engine at the reference data size (T-038), one
 * group name per operation, cycling through a fixed corpus of {@value #CORPUS_SIZE} names. Sample
 * mode records every operation's time, so the result has percentiles, not just a mean. Each stage
 * gets the previous stage's output for the same name, computed in setup, so a stage is timed alone.
 * The design's budget per stage is in docs/design/14-stack-deployment.md; the limits are in
 * perf/thresholds.json. Run with {@code ./scripts/perf.sh engine}, never in {@code verify}.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.SampleTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 2)
// A fixed heap keeps the collector's behaviour the same from fork to fork.
@Fork(
        value = 2,
        jvmArgsAppend = {"-Xms1g", "-Xmx1g"})
// JMH's @Setup initialises the fields before any benchmark method runs.
@SuppressWarnings("NullAway.Init")
public class EngineBenchmark {

    /** The benchmark methods, which perf/thresholds.json names. */
    public static final List<String> NAMES = List.of("normalise", "match", "coverage", "policy", "screen");

    /** A power of two, so the cursor wraps with a mask. */
    static final int CORPUS_SIZE = 4_096;

    static final long SEED = 38;

    private EngineSnapshot snapshot;
    private PolicyProfile profile;
    private String[] texts;
    private ScreeningRequest[] requests;
    private List<List<NormalisedText>> candidates;
    private PolicyInput[] policyInputs;

    /** Each thread's place in the corpus. */
    @State(Scope.Thread)
    public static class Cursor {
        private int next;

        int advance() {
            int current = next;
            next = (current + 1) & (CORPUS_SIZE - 1);
            return current;
        }
    }

    @Setup(Level.Trial)
    public void setUp() {
        snapshot = ReferenceData.snapshot(1, List.of());
        profile = PolicyProfile.defaultProfile();
        texts = GroupNameCorpus.generate(CORPUS_SIZE, SEED).toArray(String[]::new);
        requests = new ScreeningRequest[CORPUS_SIZE];
        candidates = new ArrayList<>(CORPUS_SIZE);
        policyInputs = new PolicyInput[CORPUS_SIZE];
        for (int i = 0; i < CORPUS_SIZE; i++) {
            requests[i] = new ScreeningRequest(texts[i], TextType.GROUP_NAME, profile.name());
            List<NormalisedText> forms = snapshot.normaliser().normalise(texts[i]);
            candidates.add(forms);
            ScreeningResult result = snapshot.screen(requests[i]);
            policyInputs[i] =
                    new PolicyInput(result.signals(), snapshot.vocabulary().coverage(forms.getFirst()));
        }
    }

    @Benchmark
    public List<NormalisedText> normalise(Cursor cursor) {
        return snapshot.normaliser().normalise(texts[cursor.advance()]);
    }

    /** Restricted names and the lexicon together: the design budgets them as one stage. */
    @Benchmark
    public void match(Cursor cursor, Blackhole sink) {
        List<NormalisedText> forms = candidates.get(cursor.advance());
        sink.consume(snapshot.restrictedNames().match(forms));
        sink.consume(snapshot.lexicon().match(forms));
    }

    @Benchmark
    public Coverage coverage(Cursor cursor) {
        return snapshot.vocabulary().coverage(candidates.get(cursor.advance()).getFirst());
    }

    @Benchmark
    public PolicyDecision policy(Cursor cursor) {
        return profile.decide(policyInputs[cursor.advance()]);
    }

    @Benchmark
    public ScreeningResult screen(Cursor cursor) {
        return snapshot.screen(requests[cursor.advance()]);
    }
}
