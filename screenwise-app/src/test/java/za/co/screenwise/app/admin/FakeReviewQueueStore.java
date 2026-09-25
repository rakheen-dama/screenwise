package za.co.screenwise.app.admin;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Serves fixed rows and records resolutions; the next resolution can be forced. */
final class FakeReviewQueueStore implements ReviewQueueStore {

    record Resolved(UUID itemId, ReviewVerdict verdict, String reviewer) {}

    final List<QueueRow> rows = new ArrayList<>();
    final List<Resolved> resolved = new ArrayList<>();
    Resolution next = Resolution.RESOLVED;
    int lastLimit;

    @Override
    public List<QueueRow> openAcrossClients(int limit) {
        lastLimit = limit;
        return List.copyOf(rows);
    }

    @Override
    public Resolution resolve(UUID itemId, ReviewVerdict verdict, String reviewer) {
        resolved.add(new Resolved(itemId, verdict, reviewer));
        return next;
    }
}
