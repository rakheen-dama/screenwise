package za.co.screenwise.core.testsupport.goldenset;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import za.co.screenwise.core.engine.ScreeningRequest;
import za.co.screenwise.core.engine.ScreeningResult;

/**
 * Runs golden items through a screener and builds a {@link GoldenSetRun}. Works with the
 * in-process engine ({@link #run}) or anything that answers with an {@link Observed}, such as
 * {@link HttpScreener} against a running service ({@link #runObserved}).
 */
public final class GoldenSetHarness {

    private GoldenSetHarness() {}

    /** Runs each item through an in-process screener, such as the engine. */
    public static GoldenSetRun run(List<GoldenItem> items, Function<ScreeningRequest, ScreeningResult> screener) {
        return runObserved(items, request -> Observed.of(screener.apply(request)));
    }

    /**
     * Runs each item through a screener, in order.
     *
     * @throws IllegalStateException naming the item by id if the screener throws or returns null
     */
    public static GoldenSetRun runObserved(List<GoldenItem> items, Function<ScreeningRequest, Observed> screener) {
        List<ItemOutcome> outcomes = new ArrayList<>();
        for (GoldenItem item : items) {
            Observed observed;
            try {
                observed = screener.apply(item.request());
            } catch (RuntimeException e) {
                throw new IllegalStateException("screening golden item " + item.id() + " failed", e);
            }
            if (observed == null) {
                throw new IllegalStateException("screening golden item " + item.id() + " returned nothing");
            }
            outcomes.add(new ItemOutcome(item, observed));
        }
        return new GoldenSetRun(outcomes);
    }
}
