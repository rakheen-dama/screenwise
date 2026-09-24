package za.co.screenwise.core.testsupport.goldenset;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import za.co.screenwise.core.engine.ScreeningResult;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.taxonomy.Severity;

/**
 * What a screener answered for one item, reduced to what the metrics need. Both the in-process
 * engine ({@link #of(ScreeningResult)}) and the API ({@link HttpScreener}) produce it, so the same
 * metrics code serves both.
 *
 * @param verdict the verdict returned
 * @param findings the categories found, in any order
 */
public record Observed(Verdict verdict, List<Finding> findings) {

    public Observed {
        Objects.requireNonNull(verdict, "verdict");
        findings = List.copyOf(findings);
    }

    /** Signals of severity NONE are checks that found nothing, so they are left out. */
    public static Observed of(ScreeningResult result) {
        List<Finding> findings = new ArrayList<>();
        for (Signal signal : result.signals()) {
            if (signal.severity() != Severity.NONE) {
                findings.add(new Finding(signal.category(), signal.targetGroup(), signal.severity()));
            }
        }
        return new Observed(result.verdict(), findings);
    }
}
