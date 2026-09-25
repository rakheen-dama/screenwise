# Skeleton gate (T-015)

- Date: 2026-09-25
- Scope: the walking skeleton, T-010 to T-014 (ADR 0008), and the thickening backlog T-020 to T-043
- Prepared by: Claude (T-015). The audit and the backlog revision were done by subagents. `code-reviewer` checked the report for accuracy against the repository; its corrections (marker counts, which markers moved, one unowned follow-up, a test-helper dependency) are applied.
- **Recommendation: pass.** The skeleton stands. Every deployable unit and seam exists in thin form and is covered end to end. The backlog below is revised against the code and ready to start. Merging this report is the sign-off (ADR 0008, ROADMAP Phase 1 milestone). Please review the decisions in section 6; each has a recommendation that applies unless you change it here.

## 1. What the skeleton is

| Part | Task | State |
| --- | --- | --- |
| Core engine: thin normalisation (NFKC, case, fixed digit folding), exact whole-word matching, all three restricted-name rules, coverage, policy | T-010 | Done; the four synthetic golden items pass exactly in `verify` |
| Schema, snapshot load and hot reload (LISTEN/NOTIFY with a poll fallback), async decision writer | T-011 | Done |
| `POST /v1/screen`, `GET /v1/decisions/{id}`, deep review with a fake provider, bearer tokens, `Redacted`, problem details, OpenAPI | T-012 | Done |
| Admin console: login, review queue, one-step lexicon add, CSRF, CSP | T-013 | Done |
| Container image, `prof-test`, Playwright, CI `build` and `e2e` required on `main` | T-014 | Done |

## 2. Audit

### 2.1 SKELETON markers

There are 28 markers: 14 in the app, 10 in core main (`LexiconMatcher` carries two) and 4 in core tests. All are in the agreed form, and all name a task that exists and is todo. Six pointed at tasks whose scope did not cover the work. This PR fixes them: three markers are retargeted to new tasks, and two tasks' scopes are extended to cover their markers. One more marker is reworded:

| Marker | Was | Now |
| --- | --- | --- |
| `lexicon/LexiconEditor.java`, `lexicon/LexiconConsoleProperties.java` | T-031 (importer) | **T-042**, two-person lexicon activation (new) |
| `screening/SnapshotReloader.java` (loading policy profiles) | T-025 (core only) | **T-043**, policy profiles as data (new) |
| `admin/ReviewQueueService.java`, `decision/DecisionController.java` | T-035 (had no Scope) | T-035, which now has a Scope covering the current state and appeals |
| `decision/CategoryScore.java` | T-033 (implicit) | T-033, now explicit: every category the profile checks |
| `lexicon/SeedImport.java` (reworded, not retargeted) | T-031, "importer as a command and console action" | T-031, "importer as a command": the console import action is Phase 2 |

**Gap:** the automated marker check (`SkeletonMarkersTest`) scans core only, and it does not fail when a marker names a task that is already done. New task **T-041** fixes both and also covers `e2e/tests`. It is recommended as the first task after this gate.

### 2.2 Architecture and hard rules

Most rules have an enforcing test: ArchUnit, a unit test, a Playwright spec, the Bash guard or a build check. The gaps, and where they are now owned:

| Rule | Status | Owner now |
| --- | --- | --- |
| Signals separate from verdicts | Not enforced (holds today by inspection) | T-025: ArchUnit rule stopping `match`, `normalise` and `vocab` from depending on `policy` |
| Hot path never waits on the database | Partly (unit tests only) | T-034: ArchUnit rule keeping `screening` away from JDBC and `SnapshotSource`, plus an e2e spec with Postgres paused |
| Never edit a merged migration | Not enforced | T-030: migration checksum test |
| Controllers are thin | Not enforced | T-033: ArchUnit rule (was already a criterion) |
| No screened text in logs at INFO or above | Partly (unit tests; a manual check of the log) | T-037: `redaction.spec.ts` over the container log |
| No casual dependencies (app), keep docs true, changes to rules need an ADR | Review only | Stays with review; no cheap automated check |
| No real offensive terms | Partly (`SyntheticTokensTest`, data-file permissions) | Stays; nothing scans commits or PR text |

One design-doc drift was found: `docs/design/14-stack-deployment.md` says "a durable queue in front", but the writer's queue is in memory. T-034's durability ADR must update that line (now in T-034's scope).

### 2.3 e2e coverage

`smoke.spec.ts` (3 tests), `screen.spec.ts` (14) and `feedback-loop.spec.ts` (10) cover the whole skeleton flow:
- screen, with the four golden items, no echo, validation and 401s;
- a stored decision read back for its own client only;
- deep review escalating to the queue, with rows checked in Postgres;
- console login and the anonymous redirect;
- queue Allow and Block, with the `human_review`, `exemplar` and `audit_log` rows checked;
- lexicon add, then the API blocking the term within 10 s under a higher lexicon version;
- CSRF, role 403s and CSP.

No `fixme`, `skip` or `only` is left. Fixed in this PR: the console spec skipped its database checks silently when not run against prof-test, and now annotates the skip as the API spec does. A stale comment in the smoke spec is corrected.

Not covered in e2e: reading a decision **before** its row lands (unit-tested only), the lexicon-add audit and version rows in SQL, and the API security headers. These are small; T-035 and T-036 touch those seams.

### 2.4 Latency

| Measurement | p99 | Budget |
| --- | --- | --- |
| `POST /v1/screen`, 1,000 sequential requests (T-012) | 8.6 ms and 9.9 ms | under 50 ms |
| Same, through the Spring Security chain (T-013) | 6.4 ms and 8.0 ms | under 50 ms |
| HTTP floor, liveness endpoint (T-014) | 5.5 ms | reference |
| Engine alone | not measured (about 3 to 4 ms inferred) | under 5 ms |

This is within budget with about 5 times headroom. The caveats: sequential requests only, a tiny synthetic lexicon, and one laptop. T-038 measures the engine with JMH and runs the capacity profile (10 requests/s sustained, 50/s bursts).

## 3. Backlog changes (T-020 to T-043)

Each task file cites the follow-up each addition came from. In summary:
- **Removed** scope the skeleton already delivered. Examples: T-020's NFKC and digit folding, T-023's three rules, T-030's tables, T-032's reconnect and poll, T-033's validation and OpenAPI, T-036's static tokens and security headers.
- **Folded in** every open follow-up from T-010 to T-014, including:
  - T-020: the zero-width fixture test;
  - T-030: the unique `deep_review` index and the queue index;
  - T-032: pool sizing;
  - T-034: orphan rows;
  - T-036: a deep-review rate limit;
  - T-039: the Secure cookie and HSTS.
- **Named e2e specs** where a seam now exists: `schema.spec.ts`, `import.spec.ts`, `reload.spec.ts`, `writer.spec.ts`, `security.spec.ts`, `redaction.spec.ts`, `openapi.spec.ts`, `decisions.spec.ts`.
- **New tasks:**
  - **T-041** marker scan for both modules and e2e;
  - **T-042** two-person lexicon activation, which retires the one-step exception in `security.md`;
  - **T-043** policy profiles loaded from the database, with reload on activation.
  - **T-044** benign vocabulary importers for the sources approved in `data/benign-vocab/SOURCES.md`. No task produced the vocabulary itself, and coverage is the biggest lever on the 90% target. It depends on T-024 and on H-004 being marked done.
- **Dependencies:** everything starts after T-015. T-034 now carries a human gate, because its durability ADR needs your acceptance.

Order once this gate merges, in waves that can run in parallel. `docs/plan/ORDER.md` holds the same order with the reason for each position and when each human input is needed:

1. T-041 (first), T-020, T-025, T-030, T-031, T-032, T-036, T-037, T-042
2. T-021, T-023, T-024, T-034, T-043
3. T-022, T-044
4. T-026
5. T-033, T-038
6. T-035, T-039
7. T-040 (Phase 1 gate)

**Phase 2 notes:**
- console OIDC login with login throttling, a session cap and htmx-aware session expiry;
- console queue polish (T-013 follow-up 10): the 5-second refresh re-blurs text a reviewer has revealed, and a 404 or 409 from Allow or Block needs an `htmx:responseError` handler to show a message;
- replay and diff;
- restricted-name editing;
- async deep review with webhooks, timeouts, a circuit breaker and rationale validation;
- webhook notification of human outcomes;
- multi-instance rate limiting;
- a console page for policy profiles.

## 4. Changes made in this PR

- Markers (section 2.1):
  - three retargeted: two to T-042, one to T-043;
  - one reworded (`SeedImport`);
  - T-035's and T-033's scopes extended so their markers are covered.
  - `security.md`, the runbook, `application.yml` and the add-term page now say two-person activation arrives with T-042.
- ROADMAP: Phase 2 notes that two-person activation of new lexicon terms comes earlier (T-042).
- e2e: the shared `onProfTestDb` helper, and the stale comment.
- The backlog task files, and the three new tasks.

## 5. Risks

- **Data is still the critical path.** H-002 (lexicon), H-003 (restricted names, now drafted by Claude for your approval) and H-005 (golden set) are open. The engine thickens on synthetic data until they land. The Phase 1 exit needs the golden set.
- **Two ADRs are coming for your acceptance:** T-020 (ICU4J or JDK-only confusables) and T-034 (decision durability).
- **The capacity numbers are assumptions** (H-006) until T-038 runs.

## 6. Decisions for the owner

Each has a recommendation, which applies on merge unless you change it here.

1. **Shadow mode leaves the console unexposed** (T-039). Recommendation: yes. Phase 1 shadow mode needs no reviewer action, so console OIDC and login throttling can wait for Phase 2. If you want reviewers on the console during shadow mode, the OIDC work moves into Phase 1 and T-039 depends on it.
2. **T-042 in Phase 1.** Recommendation: yes. It is about half a day, and it removes a standing exception to the security standard before any real deployment.
3. **Lexicon id allocation** (inbox, open). T-031 now guards against overwriting console-created rows whatever you answer. The recommended rule, a reserved id range for console entries, still needs your answer before Phase 2 console editing.
4. **Verified-owner claim** (T-023, T-033). What counts as a claim, and how does a client send one? The core seam gets built; the API field waits for your answer.
5. **Retention period** for `decision.original_text` (design proposes 12 months; information officer), and whether `exemplar.normalised_text` follows it. T-030 raises it in the inbox.
6. **Identity provider and claim names** for API JWTs, and how the first shadow client gets credentials (T-036, which has a human gate).
7. **Hosting target** for shadow mode (T-039).

## Sign-off

Merging this report is the owner's sign-off that the skeleton stands and that the thickening tasks may start.
