package za.co.screenwise.core.perf;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;
import za.co.screenwise.core.testsupport.DataDirectory;

/**
 * The latency limits in {@code perf/thresholds.json} (T-038): what {@link PerfGate} holds the engine
 * benchmarks to, and what {@code e2e/load/load.mjs} holds the API to under the capacity profile. The
 * phase gate reads the same file. Loosening a limit is a human's decision.
 *
 * @param version format version, {@link #VERSION}
 * @param engine limits on the JMH benchmarks
 * @param api limits on the API load test, and its load
 */
public record PerfThresholds(int version, Engine engine, Api api) {

    public static final int VERSION = 1;

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES)
            .build();

    public PerfThresholds {
        if (version != VERSION) {
            throw new IllegalArgumentException("thresholds version must be " + VERSION);
        }
    }

    /**
     * Limits on the JMH benchmarks.
     *
     * @param p99Millis the most each benchmark's p99 may take, by benchmark name
     * @param maxForkSpread how far apart the forks' medians may be, as a share of the smallest
     * @param forkSpreadFromMillis the spread is checked for benchmarks whose median is at least this;
     *     below it a fork's median is a few ticks of the timer, and memory placement moves it more than
     *     10% from fork to fork, a tenth of a microsecond against limits of milliseconds (T-038)
     */
    public record Engine(Map<String, Double> p99Millis, double maxForkSpread, double forkSpreadFromMillis) {
        public Engine {
            p99Millis = Map.copyOf(p99Millis);
            if (p99Millis.isEmpty() || p99Millis.values().stream().anyMatch(limit -> !(limit > 0))) {
                throw new IllegalArgumentException("engine p99 limits must be present and positive");
            }
            if (!(maxForkSpread > 0 && maxForkSpread < 1)) {
                throw new IllegalArgumentException("maxForkSpread must be between 0 and 1");
            }
            if (!(forkSpreadFromMillis >= 0)) {
                throw new IllegalArgumentException("forkSpreadFromMillis must not be negative");
            }
        }
    }

    /**
     * Limits on the API under load, and the load itself; {@code e2e/load/load.mjs} applies them.
     *
     * @param p50Millis the most any phase's median may take
     * @param p99Millis the most any phase's p99 may take
     * @param maxErrors failed requests allowed over the whole run
     * @param profile the load, phase by phase, in order
     */
    public record Api(double p50Millis, double p99Millis, int maxErrors, List<Phase> profile) {
        public Api {
            profile = List.copyOf(profile);
            if (!(p50Millis > 0 && p99Millis >= p50Millis) || maxErrors < 0 || profile.isEmpty()) {
                throw new IllegalArgumentException("api limits must be positive, p50 at most p99, and a profile given");
            }
        }
    }

    /** Requests at {@code perSecond} for {@code seconds}. */
    public record Phase(String phase, int perSecond, int seconds) {
        public Phase {
            if (phase.isBlank() || perSecond < 1 || seconds < 1) {
                throw new IllegalArgumentException("a phase needs a name, a rate and a duration");
            }
        }
    }

    /** The repository's {@code perf/thresholds.json}. */
    public static PerfThresholds committed() {
        Path file = DataDirectory.find().resolveSibling("perf").resolve("thresholds.json");
        try {
            return parse(Files.readString(file));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Reads a thresholds file's text.
     *
     * @throws IllegalArgumentException if the text is not a complete, valid thresholds file with no unknown fields
     */
    public static PerfThresholds parse(String json) {
        try {
            return JSON.readValue(json, PerfThresholds.class);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("perf thresholds are invalid: " + e.getOriginalMessage(), e);
        }
    }
}
