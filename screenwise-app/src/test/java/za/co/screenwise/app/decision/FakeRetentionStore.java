package za.co.screenwise.app.decision;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;

/** Holds decision texts in memory and hashes them as the SQL does; can fail every call. */
final class FakeRetentionStore implements RetentionStore {

    static final class Row {
        final Instant createdAt;
        final String normalisedText;
        String originalText;
        boolean hashed;

        Row(Instant createdAt, String originalText, String normalisedText) {
            this.createdAt = createdAt;
            this.originalText = originalText;
            this.normalisedText = normalisedText;
        }
    }

    final List<Row> rows = new ArrayList<>();
    /** When each appeal still holding a reason was queued. */
    final List<Instant> appealReasons = new ArrayList<>();

    final List<Instant> appealCutoffs = new ArrayList<>();
    final List<Instant> cutoffs = new ArrayList<>();
    final List<Integer> limits = new ArrayList<>();
    boolean fail;
    boolean failClearing;

    Row add(Instant createdAt, String text) {
        Row row = new Row(createdAt, text, text.toLowerCase(Locale.ROOT));
        rows.add(row);
        return row;
    }

    @Override
    public int hashOriginalText(Instant cutoff, int limit, UnaryOperator<String> hash) {
        if (fail) {
            throw new IllegalStateException("database unavailable");
        }
        cutoffs.add(cutoff);
        limits.add(limit);
        List<Row> expired = rows.stream()
                .filter(row -> !row.hashed && row.createdAt.isBefore(cutoff))
                .limit(limit)
                .toList();
        for (Row row : expired) {
            row.originalText = hash.apply(row.originalText);
            row.hashed = true;
        }
        return expired.size();
    }

    @Override
    public int clearAppealReasons(Instant cutoff) {
        if (failClearing) {
            throw new IllegalStateException("database unavailable");
        }
        appealCutoffs.add(cutoff);
        int before = appealReasons.size();
        appealReasons.removeIf(queuedAt -> queuedAt.isBefore(cutoff));
        return before - appealReasons.size();
    }
}
