package za.co.screenwise.core.data;

import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** Remembers where each id was first defined, so a duplicate is reported within a file and across files. */
final class IdRegistry {

    private final Map<String, String> firstSeen = new HashMap<>();

    /** Records {@code id}; returns where it was defined before ({@code source:line}), or null if it is new. */
    @Nullable
    String register(String id, String source, int line) {
        return firstSeen.putIfAbsent(id, source + ":" + line);
    }
}
