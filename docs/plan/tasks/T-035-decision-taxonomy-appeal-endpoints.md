---
id: T-035
title: "Decision current state, taxonomy and appeal endpoints"
phase: 1
status: in_progress
owner: agent
model: opus
depends_on: [T-033]
human_gate: false
design_refs: [docs/design/03-api.md, docs/design/10-data-model.md, docs/design/11-feedback-admin.md]
---

## Goal

The remaining Phase 1 endpoints: `GET /v1/decisions/{id}` reporting a decision's current state after deep and human review (a client that allowed a REVIEW provisionally polls it to learn the final outcome; owner's answer in `15-delivery-risks.md`), `GET /v1/taxonomy`, and `POST /v1/decisions/{id}/appeal` feeding the review queue.

## Scope

**Delivered by the skeleton (T-012):** `GET /v1/decisions/{id}` reads the writer's pending map, then the table, scoped to the calling client (another client's id is 404); after deep review the stored outcome is returned with `ESCALATED` and a rationale.

**Remaining:**

- Current state (the markers on `DecisionController` and `ReviewQueueService`; from T-013 follow-up 5): decisions are append-only (section 11), so the response derives the current outcome from the Tier 1 verdict, any `deep_review` row and any `human_review` row. Define the shape in `03-api.md` (recommended: `verdict` is the current outcome, `recommendedAction` becomes `NONE` once a human has decided, and an `outcome` object names the stage that produced it and when).
- `GET /v1/taxonomy`: categories, target groups and severities from the enums; an `ETag` from the content and `304` on `If-None-Match`; bearer token required like every `/v1` call.
- `POST /v1/decisions/{id}/appeal`: an optional bounded `reason` treated as screened text (`Redacted`, never logged); creates a `review_queue_item` with reason `APPEAL` for the client's own decision (another client's is 404); idempotent: a second appeal while one is open returns the same item and creates no row; appeals appear in the console queue with their reason.
- `docs/api/openapi.yaml` updated; `e2e/tests/api/openapi.spec.ts` still passes.

## Out of scope

- Webhooks and `mode=async` (Phase 2), a human-outcome notification (Phase 2), console handling of appeals beyond listing them (Phase 2).

## Acceptance criteria

- [ ] Unit contract tests for the derived current state (Tier 1 only, after deep review, after human review), the taxonomy `ETag`, and appeal creation, idempotence and tenant scoping.
- [ ] `e2e/tests/console/feedback-loop.spec.ts` extended: after the reviewer allows or blocks an escalated item, `GET /v1/decisions/{id}` as client A shows the human outcome with `recommendedAction: NONE`.
- [ ] `e2e/tests/api/decisions.spec.ts`: taxonomy with `ETag` and `304`; an appeal creates one queue row (checked with `sql`); a second appeal creates none; client B appealing client A's decision is 404.
- [ ] The `SKELETON` markers on `DecisionController` and `ReviewQueueService` are removed; `docs/design/03-api.md` and `docs/api/openapi.yaml` match; `./scripts/verify.sh` and `./scripts/e2e.sh` pass.

## Plan

**Current state (`decision`).** `StoredDecision` gains `createdAt`. `DecisionRepository.laterStages(id, clientId)` reads the `deep_review` row and the latest `human_review` row, both scoped by `client_id`, into `LaterStages`. A pending decision has neither, because deep review and appeals need the stored row, so the lookup skips that query. A pure `DecisionResponse.current(decision, laterStages)` derives the response: the human verdict wins over deep review, and deep review wins over the first call. It adds an `outcome` object (`stage`: `SCREEN`, `DEEP_REVIEW` or `HUMAN_REVIEW`, and `decidedAt`). `recommendedAction` follows the verdict, so a human's ALLOW or BLOCK gives `NONE`. The deep-review `rationale` stays as history. Only `GET` carries `outcome`; screen and deep-review responses are unchanged.

**Taxonomy (`screening`).** `Taxonomy` service builds the body once from the core enums (`categories`, `targetGroups`, `severities` as string lists in declaration order) and a strong `ETag` (SHA-256 of the body's JSON). `TaxonomyController` answers `304` through `WebRequest.checkNotModified`, with `Cache-Control: no-cache` so a client revalidates rather than never storing.

**Appeals (`decision`).** `AppealController` handles `POST /v1/decisions/{id}/appeal` with an optional body `{reason}` (`Redacted`, at most 500 code points, no control characters; a blank reason counts as absent). `AppealService` runs `DecisionLookup.findStored`, which gives 404 for another client's decision and 503 while a decision is pending. A decision whose text is hashed gets 409. `AppealStore.open(...)` does `insert ... on conflict do nothing` against a new partial unique index (one OPEN `APPEAL` item per client and decision), and on conflict returns the existing item. The response is 202 `{appealId, decisionId, status: OPEN}`, the same for a repeat. The shared printable check moves to `platform.PrintableText`.

**Migration.** `review_queue_item.appeal_reason text` plus the partial unique index. Retention (`RetentionStore.clearAppealReasons`) nulls reasons on items older than the period, which is the same rule as the decision text (security standard: storage follows retention).

**Console.** `QueueRow` carries the appeal reason, and `queue.html` shows it under the reason code (`data-testid="appeal-reason"`), blurred like severe text. Remove both SKELETON markers.

**Docs and contract.** `03-api.md` (current-state shape, taxonomy, appeal rules, 409 wording), `10-data-model.md`, `13-privacy-security.md`, `OpenApiConfiguration.ERRORS` and the 409 description, `docs/api/openapi.yaml` (hand-written, then confirmed against the served copy that CI's e2e job leaves).

**Tests.** `DecisionResponseTest` (Tier 1 only, after deep, after human, human without deep), `DecisionLookupTest`/`JdbcDecisionRepositoryTest` (client scoping of `laterStages`), `TaxonomyTest` and `TaxonomyControllerTest` (ETag, 304, HEAD), `AppealServiceTest` (creation, idempotence, tenant 404, hashed 409, validation), `JdbcAppealStoreTest` (client id passed, conflict path), retention tests, queue template test. e2e: new `api/decisions.spec.ts`, an extended `feedback-loop.spec.ts`, and path lists in `openapi.spec.ts`.

**Risks.** OpenAPI drift can only be confirmed by e2e, which here means CI (local Docker needs approval in headless runs). The appeal-insert race is covered by the unique index.

## Follow-ups
