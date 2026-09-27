package za.co.screenwise.app.screening;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.IllformedLocaleException;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import za.co.screenwise.app.decision.DecisionRecord;
import za.co.screenwise.app.decision.DecisionResponse;
import za.co.screenwise.app.decision.DecisionWriter;
import za.co.screenwise.app.decision.StoredDecision;
import za.co.screenwise.app.platform.ApiProblem;
import za.co.screenwise.app.platform.Redacted;
import za.co.screenwise.app.security.ClientId;
import za.co.screenwise.core.EngineSnapshot;
import za.co.screenwise.core.ScreeningEngine;
import za.co.screenwise.core.engine.ScreeningRequest;
import za.co.screenwise.core.engine.ScreeningResult;
import za.co.screenwise.core.engine.TextType;

/**
 * The first call (ADR 0003): validate, screen against the current snapshot (through the {@link
 * ResultCache}), hand the decision to the writer, answer. Nothing here waits on the database or the
 * network.
 *
 * <p>With a {@code clientRef}, the decision id is derived ({@link DecisionIds}), so a replay gets the
 * same decision on any instance (ADR 0011). When the writer's queue is full the call is 503: no
 * decision is answered without a record.
 *
 * <p>Validation happens before any work, and a rejection names the field and the rule, never the
 * value: the text is screened content, and the profile name and locale are client-supplied.
 */
@Service
public class ScreeningService {

    private static final Logger log = LoggerFactory.getLogger(ScreeningService.class);

    static final String DEFAULT_PROFILE = "default";
    static final String DECISION_ID_KEY = "screenwise.decision.id";
    static final int GROUP_NAME_MAX_CODE_POINTS = 100;
    static final int CLIENT_REF_MAX_LENGTH = 128;
    /** How long a client is asked to wait when the writer's queue is full. */
    static final Duration QUEUE_FULL_RETRY_AFTER = Duration.ofSeconds(10);

    private final ScreeningEngine engine;
    private final ResultCache results;
    private final DecisionWriter writer;
    private final Clock clock;
    private final ScreeningMetrics metrics;
    private final ObservationRegistry observations;

    ScreeningService(
            ScreeningEngine engine,
            ResultCache results,
            DecisionWriter writer,
            Clock clock,
            ScreeningMetrics metrics,
            ObservationRegistry observations) {
        this.engine = engine;
        this.results = results;
        this.writer = writer;
        this.clock = clock;
        this.metrics = metrics;
        this.observations = observations;
    }

    /**
     * Screens one request for {@code client}.
     *
     * @throws ApiProblem 400 if the request breaks a validation rule, 503 if the decision cannot be
     *     queued for writing
     */
    public DecisionResponse screen(ClientId client, ScreenRequestBody body) {
        // One read of the snapshot: the profile is checked against the snapshot that screens.
        EngineSnapshot snapshot = engine.current();
        ScreeningRequest request = validate(body, snapshot);
        long started = System.nanoTime();
        ScreeningResult result = results.screen(snapshot, request);
        long engineNanos = System.nanoTime() - started;
        metrics.record(request.textType(), result, engineNanos);
        Optional<String> clientRef = Optional.ofNullable(body.clientRef());
        UUID id = clientRef
                .map(ref -> DecisionIds.derived(client.value(), ref, request, result))
                .orElseGet(UUID::randomUUID);
        DecisionRecord decision = new DecisionRecord(id, client.value(), request, result, clock.instant(), clientRef);
        correlate(decision.id());
        // Ties the log line's trace id to the decision; the id and verdict only, never the text.
        log.debug("Decision {}: {} in {} µs", decision.id(), result.verdict(), engineNanos / 1_000);
        if (!writer.submit(decision)) {
            throw ApiProblem.serviceUnavailable("The service is at capacity; try again later.", QUEUE_FULL_RETRY_AFTER);
        }
        return DecisionResponse.of(StoredDecision.of(decision));
    }

    /**
     * Puts the decision id on the current observation's span (the HTTP server's, or a child of it in
     * the same trace), the one correlation attribute a span may carry:
     * high cardinality, so it never becomes a metric tag, and never the text.
     */
    private void correlate(UUID decisionId) {
        Observation current = observations.getCurrentObservation();
        if (current != null) {
            current.highCardinalityKeyValue(DECISION_ID_KEY, decisionId.toString());
        }
    }

    private static ScreeningRequest validate(ScreenRequestBody body, EngineSnapshot snapshot) {
        TextType textType = textType(body.textType());
        String text = text(body.text(), textType);
        String profile = body.policyProfile() == null ? DEFAULT_PROFILE : body.policyProfile();
        if (!snapshot.profiles().containsKey(profile)) {
            throw ApiProblem.badRequest("policyProfile is not a known policy profile.");
        }
        Optional<Locale> localeHint = localeHint(body.localeHint());
        String clientRef = body.clientRef();
        if (clientRef != null) {
            if (clientRef.codePointCount(0, clientRef.length()) > CLIENT_REF_MAX_LENGTH) {
                throw ApiProblem.badRequest("clientRef must be at most " + CLIENT_REF_MAX_LENGTH + " characters.");
            }
            // Stored with the decision: a character the database refuses would leave an answered
            // decision without a record (ADR 0011).
            requirePrintable(clientRef, "clientRef");
        }
        return new ScreeningRequest(text, textType, localeHint, profile);
    }

    private static TextType textType(@Nullable String value) {
        if (value == null) {
            throw ApiProblem.badRequest("textType is required.");
        }
        for (TextType type : TextType.values()) {
            if (type.name().equals(value)) {
                return type;
            }
        }
        throw ApiProblem.badRequest("textType is not a known text type.");
    }

    private static String text(@Nullable Redacted value, TextType textType) {
        if (value == null) {
            throw ApiProblem.badRequest("text is required.");
        }
        String text = value.reveal();
        if (text.codePoints().allMatch(ScreeningService::isSpace)) {
            throw ApiProblem.badRequest("text must not be blank.");
        }
        int max = switch (textType) {
            case GROUP_NAME -> GROUP_NAME_MAX_CODE_POINTS;
        };
        if (text.codePointCount(0, text.length()) > max) {
            throw ApiProblem.badRequest("text must be at most " + max + " code points for " + textType + ".");
        }
        requirePrintable(text, "text");
        return text;
    }

    /** Refuses control characters, which mean nothing in a name or a reference, and lone surrogates. */
    private static void requirePrintable(String value, String field) {
        for (int i = 0; i < value.length(); ) {
            int codePoint = value.codePointAt(i);
            if (Character.getType(codePoint) == Character.CONTROL) {
                throw ApiProblem.badRequest(field + " must not contain control characters.");
            }
            if (Character.getType(codePoint) == Character.SURROGATE) {
                throw ApiProblem.badRequest(field + " must not contain unpaired surrogates.");
            }
            i += Character.charCount(codePoint);
        }
    }

    /** Whitespace, including the no-break spaces {@link String#isBlank()} does not count. */
    private static boolean isSpace(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
    }

    private static Optional<Locale> localeHint(@Nullable String value) {
        if (value == null) {
            return Optional.empty();
        }
        try {
            Locale locale = new Locale.Builder().setLanguageTag(value).build();
            if (locale.getLanguage().isEmpty()) {
                throw ApiProblem.badRequest("localeHint must be a BCP 47 language tag.");
            }
            return Optional.of(locale);
        } catch (IllformedLocaleException e) {
            throw ApiProblem.badRequest("localeHint must be a BCP 47 language tag.");
        }
    }
}
