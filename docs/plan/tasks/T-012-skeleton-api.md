---
id: T-012
title: "Skeleton 3 of 6: screen, decision and deep-review endpoints with a fake provider"
phase: 1
status: in_progress
owner: agent
model: opus
depends_on: [T-011]
human_gate: false
design_refs: [docs/design/03-api.md, docs/design/06-deep-review.md, docs/adr/0005-deep-review-anthropic-spring-ai.md]
---

## Goal

The three calls a client makes, wired to the real engine and store, with the deep-review seam in place behind a fake provider.

## Scope

- `POST /v1/screen`: validation (text present, code-point cap, known text type and profile), engine call, cache, async write, response exactly as `docs/design/03-api.md`. RFC 9457 problem details.
- `GET /v1/decisions/{id}`: from the writer's pending map or the table, scoped to the client.
- `POST /v1/decisions/{id}/deep-review`: `DeepReviewProvider` interface; `FakeDeepReviewProvider` returns ESCALATED and inserts a `review_queue_item`. The real Anthropic provider comes in Phase 2.
- Authentication skeleton: a static bearer token per client from configuration (`screenwise.clients[]`), mapped to `client_id`. OAuth2 replaces it in T-036.
- `Redacted` wrapper for screened text so it cannot be logged by accident; the structured JSON log layout.
- OpenAPI document served at `/v3/api-docs` with synthetic examples.
- Turn the app coverage gate on.
- Record the p99 of `POST /v1/screen` with `node e2e/load/p99.mjs` (1,000 sequential requests against `prof-test`, `KEEP_STACK=1 ./scripts/e2e.sh --grep @smoke` first) in `PROGRESS.md`; T-014 could only measure a stand-in endpoint.

## Acceptance criteria

- [ ] Unit tests (MockMvc or `RestTestClient` with the engine and repositories faked) for success, each validation error, unknown decision, wrong client, and that no response contains matched terms or the input text.
- [ ] A Playwright API spec `e2e/tests/api/screen.spec.ts` covers the four golden items and a deep-review escalation against `prof-test` (lands with T-014's project; write it here, it runs there).
- [ ] App coverage gate on and met; `./scripts/verify.sh` passes.

## Plan

Feature packages as `screenwise-app/CLAUDE.md` lays them out. Controllers only validate, call one service and map the result.

**`platform`** (shared plumbing)
- `Redacted`: final class holding screened text. `toString` prints only the code-point count; Jackson reads it from a JSON string; it has no JSON writer, so it cannot be serialised back by accident.
- `ProblemDetailsAdvice` (`@RestControllerAdvice` extending `ResponseEntityExceptionHandler`): RFC 9457 bodies for `ApiProblem` (a status plus a fixed detail) and for Spring's own errors (unreadable body, type mismatch, 404). Details are fixed strings that name a field, never a value.
- Structured logging: `logging.structured.format.console: ecs` (built into Boot).
- `OpenApiConfiguration`: bearer security scheme and title. springdoc `springdoc-openapi-starter-webmvc-api` 3.1.1 (no UI) serves `/v3/api-docs`. This is a new runtime dependency, not in the Boot BOM; the PR says why. DTOs carry `@Schema` examples built from synthetic tokens only.

**`security`** (skeleton; T-036 replaces it)
- `ApiClientProperties` (`screenwise.clients[]`: id and token). Ids and tokens must be non-blank and unique, and tokens at least 16 characters. The default profile has no clients, so every `/v1` call is 401.
- `BearerTokenFilter` on `/v1/*`: compares SHA-256 digests with `MessageDigest.isEqual` against every client; on no match it returns 401 problem+json with `WWW-Authenticate: Bearer`. On a match it sets the `ClientId` request attribute.
- `ClientId` record (published).

**`decision`**
- `DecisionWriter` gains a pending map (id to record), removed after the commit or when the record is dropped, so a decision is readable from the moment it is answered.
- `DecisionRepository.find(id, clientId)` selects the row and its signals.
- `DecisionLookup.find(id, clientId)` checks pending first, then the table. The client id is always part of the lookup, so another client's id gives 404, not 403.
- `StoredDecision` (id, clientId, `Redacted` text, verdict, confidence, reason codes, versions, `CategoryScore`s).
- `CategoryScore.from(signals)` groups by category and target, keeping the maximum score and severity. Evidence never leaves the app.
- `DecisionResponse` is the one API shape for all three calls. `DecisionVerdict` is ALLOW, BLOCK, REVIEW or ESCALATED; ESCALATED is not a core verdict (T-003 follow-up 6). The response has `rationale` only after deep review. `recommendedAction` is NONE, DEEP_REVIEW (for REVIEW) or HUMAN_REVIEW (for ESCALATED; this value is new and documented in `03-api.md`).
- `DecisionController`: `GET /v1/decisions/{id}`.

**`screening`**
- `ScreenRequestBody(Redacted text, String textType, @Nullable policyProfile, clientRef, localeHint)`.
- `ScreeningService.screen(clientId, body)` validates before any work:
  - text present and not blank;
  - 1 to 100 code points for GROUP_NAME;
  - no C0/C1 control characters and no unpaired surrogates;
  - a known text type;
  - a profile present in the snapshot this call uses (one `engine.current()` read, so a swap cannot remove the profile between check and screen; T-010 follow-up);
  - a well-formed locale tag;
  - `clientRef` at most 128 characters.
  It then screens, submits a `DecisionRecord` to the writer and returns the response. Nothing on this path touches the database.
- `ScreenController`: `POST /v1/screen`.
- **Cache: not in this task.** The Caffeine decision cache and `clientRef` idempotency are T-034's scope. Here "cache" means the writer's pending map above. `clientRef` is validated but not yet used.

**`deepreview`**
- `DeepReviewProvider` interface: `DeepReviewOutcome review(DeepReviewRequest)`. `FakeDeepReviewProvider` returns ESCALATED; it is registered only when `screenwise.deep-review.provider=fake` (the e2e profile).
- `DeepReviewService.review(decisionId, clientId)`:
  - unknown decision or another client's: 404;
  - verdict not REVIEW: 409. This also means restricted-name hits, which always BLOCK, never reach a provider; a unit test proves it;
  - already reviewed: returns the stored outcome, so a retry creates no second queue item;
  - otherwise calls the provider. No provider, or a provider exception, degrades to ESCALATED.
  An ESCALATED outcome writes a `deep_review` row and a `review_queue_item` (status OPEN) in one transaction. The rule "unsure goes to the human queue" lives in the service rather than in the fake, so the Phase 2 Anthropic provider gets it for free.
- `DeepReviewController`: `POST /v1/decisions/{id}/deep-review?mode=sync`. Only `sync` is supported; any other mode is 400.

**Tests (write each first)**
- Standalone MockMvc (no Spring context) with fakes for:
  - the screen controller and service: success; each validation error; the 100 and 101 code-point boundaries; surrogate pairs; a control character; an unknown profile, type and locale; an unreadable body; and no response containing the input or an evidence id;
  - the bearer filter: missing, wrong and valid tokens;
  - the decision lookup: pending path, table path, wrong client, and that the client id reaches the repository;
  - the deep-review service: escalated, restricted, not REVIEW, provider failure, no provider, already reviewed;
  - the writer's pending map;
  - `Redacted`;
  - `CategoryScore`;
  - the client properties.
- e2e: remove the fixmes in `screen.spec.ts`; add unknown decision 404, deep review of a BLOCK 409, the decision row landing then being read from the table, the queue item row landing (checked with `docker exec prof-test-postgres psql`), and `/v3/api-docs` listing the three paths.

**Gate:** remove `jacoco.check.skip` from the app POM, then run `verify`, `e2e.sh`, and p99 in `PROGRESS.md`.

**Risks:**
- springdoc on Boot 4.1 with Jackson 3; proven only by e2e.
- Coverage is uncertain because the JDBC classes can only be tested through e2e (measured below).
- The response contract details (HUMAN_REVIEW, 409) are skeleton choices that T-033 polishes.

## Follow-ups

1. **Phase 2 deep review (propose tasks when Phase 2 is planned):**
   - `mode=async` with a webhook;
   - provider timeouts and circuit breaking (required by `security.md` once a provider calls the network);
   - similar past decisions, taxonomy definitions and profile intent in `DeepReviewRequest`.
   These are Javadoc notes on `DeepReviewService` and `DeepReviewRequest`, not `SKELETON` markers, because no task id exists yet.
2. **T-030 or T-034:** two concurrent deep-review calls for one decision can both pass the "already reviewed?" check and queue twice. A unique index on `deep_review (client_id, decision_id)` with the insert handling the conflict closes this. Retries in sequence are already idempotent.
3. **T-034:** `clientRef` is validated (at most 128 characters) but neither stored nor used. Idempotency on it is T-034's scope, and so is the Caffeine decision cache. "Cache" in this task is the writer's pending map.
4. **T-036:** request size cap. `/v3/api-docs` is public in every profile; decide whether it stays so. `ProblemDetailsAdvice` covers MVC errors, but the 401 body is written by the filter; Spring Security's entry point must keep that shape.
5. **T-037:** the `SKELETON` marker scan still covers only core (T-010 follow-up). An app twin would have caught the two "Phase 2" markers this task first wrote.
6. **T-033:** `CategoryScore` reports only categories with signals. The design's example shows every checked category, even with a score near 0.
7. **T-034:** if the writer drops a decision's batch after it was deep-reviewed from the pending map, the `deep_review` and `review_queue_item` rows point at a decision that was never stored (security review). T-034's durability choice should close this: flush before recording, or let queue readers tolerate orphans.
8. **T-020:** validation rejects control characters but not invisible format characters (`Cf`: zero-width, bidi). The skeleton normaliser does not strip them, so a zero-width character inside a lexicon term evades matching until T-020. T-020 needs a test with one inside a fixture term.
9. **T-036:** per-client rate limits on deep review. Each call costs LLM spend in Phase 2. A 404 for another client's pending decision skips the database round trip, so timing differs; this matters only for someone who already holds another tenant's UUIDv4.
10. **Phase 2 provider:** validate the rationale against a schema and make sure it never quotes the input. Refuse decisions past retention, whose text is a salted hash.

