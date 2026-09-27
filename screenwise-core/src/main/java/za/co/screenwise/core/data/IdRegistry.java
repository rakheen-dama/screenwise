package za.co.screenwise.core.data;

import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** Remembers where each id was first defined, so a duplicate is reported within a file and across files. */
final class IdRegistry {

    /** Where an id was first defined; prints as {@code source:line}. */
    record Location(String source, int line) {
        @Override
        public String toString() {
            return source + ":" + line;
        }
    }

    private final Map<String, Location> firstSeen = new HashMap<>();

    /** Records {@code id}; returns where it was defined before ({@code source:line}), or null if it is new. */
    @Nullable
    String register(String id, String source, int line) {
        Location earlier = firstSeen.putIfAbsent(id, new Location(source, line));
        return earlier == null ? null : earlier.toString();
    }

    /** Where {@code id} was first defined, or null if it was never registered. */
    @Nullable
    Location where(String id) {
        return firstSeen.get(id);
    }
}
