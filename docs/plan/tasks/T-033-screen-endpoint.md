---
id: T-033
title: "Screen endpoint completion: full contract, committed OpenAPI, contract tests"
phase: 1
status: done
owner: agent
model: opus
depends_on: [T-026]
human_gate: false
design_refs: [docs/design/03-api.md]
---

## Goal

The skeleton endpoint (T-012) becomes the documented contract in `docs/design/03-api.md`, backed by the complete engine.

## Scope

**Delivered by the skeleton (T-012):** validation before any work with fixed problem-details messages (RFC 9457) that never echo a value; `DecisionResponse` as the one shape for the three calls, with `ESCALATED` and `HUMAN_REVIEW` (T-003 follow-up 6); `Redacted`; `localeHint` validated and passed to the engine; OpenAPI served at `/v3/api-docs` by springdoc with synthetic examples; the 401 body from `BearerTokenFilter`; the app coverage gate on with no new exclusions (only the standard `*Application` class) (closes T-011 follow-up 5); ECS logging.

**Remaining:**

- `CategoryScore` reports every category the profile checks, with score 0 and severity NONE where nothing fired, as the design's example shows (the marker in `CategoryScore`; from T-012 follow-up 6). The checked categories come from the `PolicyProfile` (T-025).
- Confidence and reason codes flow from the full engine; `recommendedAction` for every verdict.
- Problem details for every error class in section 4, including 405, 406 and 415; 413 arrives with T-036's size cap.
- The locale hint: document in `03-api.md` whatever T-026 decided (weighting or none in Phase 1); it never skips a check.
- Verified-owner claim request field only if the inbox has answered what a claim is (T-023 built the core seam); otherwise the field stays out and the doc says so. If it goes in, a claim must be bound to the calling client (a client may claim only names it owns): since T-043, a profile's `verifiedOwners` is data any request can select by name, so the profile alone must not let one client skip another's restricted names (T-043 security review).
- `docs/api/openapi.yaml` committed; `e2e/tests/api/openapi.spec.ts` fetches `/v3/api-docs` and compares it, normalised, with the committed file, so drift fails e2e. Later API tasks (T-035, T-036) update the file.
- ArchUnit rule with a fixture: a `@RestController` class depends only on its own feature's service, its DTOs, `platform` and Spring web (controllers have no business logic).

## Out of scope

- The decision cache and idempotency (T-034), taxonomy and appeal endpoints (T-035), authentication (T-036).

## Acceptance criteria

- [x] Unit contract tests for every field and every error class; a test proves no response contains matched terms, entry ids or the input text.
- [x] `e2e/tests/api/screen.spec.ts` asserts the full response shape for each golden item, including a `categories` entry for every checked category.
- [x] `e2e/tests/api/openapi.spec.ts` passes against the committed `docs/api/openapi.yaml`.
- [x] The thin-controller ArchUnit rule has a fixture that proves it fails.
- [x] `docs/design/03-api.md` matches the served contract; the `SKELETON` marker on `CategoryScore` is removed; `./scripts/verify.sh` and `./scripts/e2e.sh` pass.

## Plan

Much of the contract exists (T-012, T-026, T-034, T-036). What is left:

1. **Categories.** `CategoryScore.from` lists every category in the taxonomy: a category with signals has its entries (one per target group), every other one a single entry with score 0 and severity NONE. "Every category the profile checks" is the whole taxonomy: `PolicyProfile` refuses a profile without thresholds for every category but RESTRICTED_NAME, and rule 1 always checks names. So the list needs no profile lookup, and a decision read back later (GET, deep review) lists the same categories. If a profile can ever switch a category off, the checked set moves onto the decision; noted in `03-api.md`. Remove the `SKELETON` marker.
2. **Error classes.** 415 exists. Add fixed details for 405 (Spring's quotes the method sent) and 406. Today `ApiAccess` denies another method on a known path with 403 `insufficient_scope`, so a 405 could never reach a client: a known path with another method now needs any authenticated caller (anonymous stays 401, unknown paths stay denied) and MVC answers 405 with `Allow`. Audit the unit tests so each class in section 4 has one asserting problem+json and a fixed detail; fill gaps.
3. **No echo.** A unit test screens several synthetic inputs (lexicon, severe fuzzy, restricted name, near miss) and proves the body has no input token, no entry id (`LEX-`, `RN-`), no evidence field, and only the documented keys.
4. **Verified-owner claim.** Inbox answer (C): no claim field in Phase 1; `03-api.md` and section 8 say so.
5. **OpenAPI.** `springdoc.writer-with-order-by-keys` for a stable document; problem-details responses declared per operation (component responses and a `Problem` schema in `OpenApiConfiguration`, referenced by `@ApiResponse` on the controllers). `docs/api/openapi.yaml` committed; `e2e/tests/api/openapi.spec.ts` fetches `/v3/api-docs.yaml` and compares it line for line (the document declares a relative server, so it names no host); on a mismatch it writes the served file to `e2e/output/openapi.yaml` (CI artefact), and `OPENAPI_UPDATE=1` writes `docs/api/openapi.yaml`. Local Docker hangs, so the committed file comes from CI's first run.
6. **Thin controllers.** `ArchitectureRules.controllersAreThin(root)`: a `@RestController` depends only on its own package's `@Service`/`@Component` classes and records, records of any feature's root package (DTOs such as `DecisionResponse`, `ClientId`), `platform`, Spring web and http, `java.lang`/`java.util`, JSpecify and OpenAPI annotations. Fixture package `archfixture.thin` with a thin controller and a fat one (another feature's service, a repository, core engine).
7. **e2e.** `screen.spec.ts` screens every item of `data/examples/golden-set-synthetic.jsonl` (the prof-test seed) and asserts the full shape: documented keys only, verdict as labelled, action for the verdict, a `categories` entry for every taxonomy category, expected categories at or above their severity, versions. Plus 405, 406 and 415 as problem details.

Risks: the OpenAPI output cannot be previewed locally (no Docker), so the first CI run is the preview; changing `ApiAccess` reverses one T-036 test case, which gets a security review.

## Follow-ups

Proposed, not started:

1. **Operation ids and tags.** springdoc names the operations `get`, `review` and `screen` and tags them `*-controller`. Give them stable names (`getDecision`, `deepReview`, `screen`) and one tag, since generated clients use them. Update `docs/api/openapi.yaml`.
2. **Problem `instance` echoes the path sent** (security review NIT). A 404 or 405 on `/v1/decisions/<anything>` repeats the segment the client sent. It is JSON-encoded, never screened text, and was already true for 400, 404 and 415. Set `instance` to the route template in `ProblemDetailsAdvice` if zero echo is wanted.
3. **e2e for a token without the call's scope on another method** (security review NIT): `GET /v1/screen` is 405 and `POST /v1/screen` is 403. Proven at unit level (`ApiAccessTest`) today.
4. **Race in `DecisionWriterTest.awaitWrittenReportsTheOutcomeOfAPendingDecision`** (T-034, code review). The waiter can register after `drainOnce()` has already dropped the decision, so it sees `NOT_PENDING`. It failed once in two local runs and passes in CI. Make the waiter register before the drain.
5. **Verified-owner claim field** when a client needs one: bound to the calling client (03-api.md).
