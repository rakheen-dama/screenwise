package za.co.screenwise.app.screening;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;
import za.co.screenwise.core.EngineSnapshot;
import za.co.screenwise.core.engine.ScreeningRequest;
import za.co.screenwise.core.engine.ScreeningResult;
import za.co.screenwise.core.engine.TextType;
import za.co.screenwise.core.policy.PolicyProfile;

/**
 * Engine results by everything that decides them (design section 5.5, ADR 0011). The key holds the
 * original text, not the normalised one: signals carry spans into the original text, so a result for
 * one spelling would store wrong evidence for another. The versions are in the key, so a lexicon,
 * model or policy change leaves old entries unreachable until they expire or are evicted. A hit
 * still becomes a new decision; only the engine's work is saved.
 *
 * <p>Metrics, untagged so they stay inside the catalogue's tag allow-list: {@code
 * screenwise.result.cache.hits} and {@code .misses} (function counters over Caffeine's statistics;
 * the hit rate is hits over both), {@code .size} (gauge).
 */
@Component
class ResultCache {

    private final Cache<Key, ScreeningResult> cache;

    ResultCache(ResultCacheProperties properties, MeterRegistry meters) {
        this.cache = Caffeine.newBuilder()
                .maximumSize(properties.maximumSize())
                .expireAfterWrite(properties.expireAfterWrite())
                .recordStats()
                .build();
        FunctionCounter.builder(
                        "screenwise.result.cache.hits", cache, c -> c.stats().hitCount())
                .register(meters);
        FunctionCounter.builder(
                        "screenwise.result.cache.misses", cache, c -> c.stats().missCount())
                .register(meters);
        meters.gauge("screenwise.result.cache.size", cache, Cache::estimatedSize);
    }

    /** The result of screening {@code request} against {@code snapshot}, from the cache when it holds it. */
    ScreeningResult screen(EngineSnapshot snapshot, ScreeningRequest request) {
        return cache.get(Key.of(snapshot, request), key -> snapshot.screen(request));
    }

    /**
     * What decides a result. {@link #toString()} leaves the text out.
     *
     * @param policyVersion the version of the profile named in the request, in the snapshot that screens
     */
    record Key(
            String text,
            TextType textType,
            Optional<Locale> localeHint,
            String policyProfile,
            Set<String> verifiedOwnerClaims,
            long lexiconVersion,
            String modelVersion,
            long policyVersion) {

        /** @throws IllegalArgumentException if the snapshot has no profile by the request's name */
        static Key of(EngineSnapshot snapshot, ScreeningRequest request) {
            PolicyProfile profile = snapshot.profiles().get(request.policyProfile());
            if (profile == null) {
                throw new IllegalArgumentException("unknown policy profile");
            }
            return new Key(
                    request.text(),
                    request.textType(),
                    request.localeHint(),
                    request.policyProfile(),
                    request.verifiedOwnerClaims(),
                    snapshot.lexiconVersion(),
                    snapshot.model().version(),
                    profile.version());
        }

        @Override
        public String toString() {
            return "Key[" + List.of(textType, policyProfile, lexiconVersion, modelVersion, policyVersion) + "]";
        }
    }
}
