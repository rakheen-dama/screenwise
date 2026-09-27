package za.co.screenwise.app.screening;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import za.co.screenwise.core.engine.ScreeningRequest;
import za.co.screenwise.core.engine.ScreeningResult;
import za.co.screenwise.core.engine.Versions;

/**
 * Decision ids for requests that carry a {@code clientRef} (ADR 0011): a version 8 UUID from a
 * SHA-256 over everything that decides the answer, so every instance, before or after a restart,
 * gives a replay the same id without asking the database. The engine is deterministic, so the same
 * inputs under the same versions also give the same answer.
 */
final class DecisionIds {

    private DecisionIds() {}

    /**
     * The id for {@code client}'s request with {@code clientRef}: equal for the same reference and
     * normalised text under the same text type, profile, locale hint, owner claims and versions;
     * different when any of them differs.
     */
    static UUID derived(String client, String clientRef, ScreeningRequest request, ScreeningResult result) {
        Versions versions = result.versions();
        List<String> claims = new ArrayList<>(request.verifiedOwnerClaims());
        claims.sort(null);
        List<String> parts = new ArrayList<>(List.of(
                client,
                clientRef,
                result.normalisedText(),
                request.textType().name(),
                request.policyProfile(),
                request.localeHint().map(Locale::toLanguageTag).orElse(""),
                Long.toString(versions.lexicon()),
                versions.model(),
                Long.toString(versions.policy())));
        parts.addAll(claims);
        return version8(sha256(parts));
    }

    /** Each part length-prefixed, so no two different lists hash the same bytes. */
    private static byte[] sha256(List<String> parts) {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("every Java platform provides SHA-256", e);
        }
        for (String part : parts) {
            byte[] bytes = part.getBytes(StandardCharsets.UTF_8);
            digest.update(
                    ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
            digest.update(bytes);
        }
        return digest.digest();
    }

    /** The first 16 bytes with the RFC 9562 version (8) and variant bits set. */
    private static UUID version8(byte[] hash) {
        hash[6] = (byte) ((hash[6] & 0x0f) | 0x80);
        hash[8] = (byte) ((hash[8] & 0x3f) | 0x80);
        ByteBuffer bytes = ByteBuffer.wrap(hash, 0, 16);
        return new UUID(bytes.getLong(), bytes.getLong());
    }
}
