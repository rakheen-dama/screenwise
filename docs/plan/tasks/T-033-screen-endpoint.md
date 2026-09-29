---
id: T-033
title: "Screen endpoint completion: full contract, committed OpenAPI, contract tests"
phase: 1
status: in_progress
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

- [ ] Unit contract tests for every field and every error class; a test proves no response contains matched terms, entry ids or the input text.
- [ ] `e2e/tests/api/screen.spec.ts` asserts the full response shape for each golden item, including a `categories` entry for every checked category.
- [ ] `e2e/tests/api/openapi.spec.ts` passes against the committed `docs/api/openapi.yaml`.
- [ ] The thin-controller ArchUnit rule has a fixture that proves it fails.
- [ ] `docs/design/03-api.md` matches the served contract; the `SKELETON` marker on `CategoryScore` is removed; `./scripts/verify.sh` and `./scripts/e2e.sh` pass.

## Plan

## Follow-ups
