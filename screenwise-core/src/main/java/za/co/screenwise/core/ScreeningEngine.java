package za.co.screenwise.core;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import za.co.screenwise.core.engine.ScreeningRequest;
import za.co.screenwise.core.engine.ScreeningResult;

/**
 * The first call's engine: screens against the current {@link EngineSnapshot}, and swaps in a new
 * one atomically when the data, model or policy changes (ADR 0003). Screening never waits on a swap
 * and never sees half of one. Thread-safe.
 */
public final class ScreeningEngine {

    private final AtomicReference<EngineSnapshot> snapshot;

    /** Starts serving {@code initial}; an engine always has a snapshot. */
    public ScreeningEngine(EngineSnapshot initial) {
        this.snapshot = new AtomicReference<>(Objects.requireNonNull(initial, "initial"));
    }

    /**
     * Screens one request against the snapshot current at the call.
     *
     * @throws IllegalArgumentException if the request names a policy profile the snapshot lacks
     */
    public ScreeningResult screen(ScreeningRequest request) {
        return snapshot.get().screen(request);
    }

    /** The snapshot new requests use. */
    public EngineSnapshot current() {
        return snapshot.get();
    }

    /** Makes {@code next} current for every request that starts after this returns; returns the one it replaced. */
    public EngineSnapshot swap(EngineSnapshot next) {
        return snapshot.getAndSet(Objects.requireNonNull(next, "next"));
    }
}
