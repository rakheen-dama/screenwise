# Phase 1 gate (T-040)

- Date: 2026-10-01
- Scope: Phase 1, the deterministic service (T-020 to T-048, ROADMAP "Phase 1: Deterministic service"), plus Phase 0's one open criterion (H-006).
- Prepared by: Claude (T-040). The evidence was gathered by five read-only subagent audits (SKELETON markers and hard rules; design-doc drift; five sampled PRs; quality debt; the Phase 2 backlog) and checked against the repository, CI and the `main` ruleset. Every number below can be re-run with the command or looked up under the CI run id given.
- Head of `main` audited: `cef9409` (PR #67, T-044).

## Recommendation: PASS WITH CONDITIONS

The service exists, is fast, observable, isolated per client, hot-reloadable and packaged, and every one of those properties is held by a test that runs on every push. Seven of the eight Phase 1 exit criteria are MET with re-runnable evidence. One is NOT MET in substance: the golden set "passes at the committed baselines" only because `data/golden-set/baseline.json` commits no limits. Measured against the 735 curated items, the engine today reaches recall 0.63 and a false-allow rate of 0.42. That is a data gap (every lexicon and restricted-name row is still an unreviewed draft, and the golden set grew from 96 to 735 items in the last two days), not an engineering one, and it sits on the human critical path (H-002, H-003, H-005) that the skeleton gate already named.

T-049's ratchet records today's numbers so they cannot get worse unnoticed; it is not a quality target, and landing it does not make criterion 1b MET.

Conditions, in order:

1. **T-049** lands before Phase 2 code touches the engine: commit ratchet limits at today's metrics so `CuratedGoldenSetTest` can fail on a regression, and produce a mismatch triage by cause and id for the H-002 and H-005 reviewers. The exit criterion is met in substance only when the owner has set real limits from reviewed data.
2. The owner answers or explicitly defers the two H-006 points still open (section 2, Phase 0 row), and decides section 8.
3. **T-050** fixes the documentation drift found in section 3.5 and adds the two missing build guards; ADR 0009 is accepted or rejected.

Phase 2 planning (`/plan-phase 2`) may start on merge: its work (LLM tier, console OIDC, replay) does not depend on the conditions. Merging this report is the owner's sign-off; not merging it is a FAIL, and the owner may choose that if a golden-set recall of 0.63 is not acceptable for a shadow deployment.

## 1. What Phase 1 delivered

| Part | Tasks | State |
| --- | --- | --- |
| Engine: multi-candidate normalisation (ICU4J confusables), lexicon matcher with match modes, allow-phrases, derived readings and bounded fuzzy matching, restricted-name matcher, vocabulary coverage, policy profiles, aggregation | T-020 to T-026, T-047, T-048 | Done; 7,694 core tests and 651 app tests pass in `verify`, none skipped |
| Persistence: hardened schema, importer, hot reload with backoff and metrics, durable-enough writer (ADR 0011), result cache, idempotency | T-030 to T-034, T-043 | Done |
| API: full `/v1/screen` contract with committed OpenAPI, decisions, taxonomy, appeals, OAuth2 resource server (Keycloak in Compose, ADR 0010), rate limits, size cap | T-033, T-035, T-036, T-046 | Done |
| Observability: Prometheus, OTel tracing bridge, redaction proven over the container log | T-037 | Done |
| Console: two-person lexicon activation | T-042 | Done |
| Delivery: benchmarks and thresholds, hardened image with SBOM and Grype scan, `prof-staging`, runbooks | T-038, T-039 | Done; human review of the runbooks is open (section 8) |
| Data tooling: starter drafts, universal lexicon, vocabulary importers | T-044, T-045, T-048 | Done; 641,484 vocabulary tokens; all lexicon rows unreviewed |

`python3 scripts/tasks.py status`: Phase 1 has 31 tasks `done` plus T-040 (this gate). The three tasks this report proposes (T-049 to T-051) are numbered Phase 1 because they are its debt, so after this PR the same command shows them as Phase 1 `todo`; they are not part of the phase's scope. Phase 0 has 8 done and 4 human tasks `todo` (H-002, H-003, H-005, H-006).

## 2. Exit criteria

| # | Criterion (ROADMAP) | Verdict | Evidence, re-runnable |
| --- | --- | --- | --- |
| 1a | All Phase 1 tasks merged | **MET** | `python3 scripts/tasks.py status`: every Phase 1 task that existed before this gate (T-020 to T-048, 31 tasks) is `done`; only T-040 itself was open. The debt tasks this report creates (T-049 to T-051) are Phase 1 by number and will show as `todo`; they are excluded from the criterion. Merged PRs #32 to #67 (`gh pr list --state merged`). |
| 1b | Golden set passes at the baselines committed in `data/golden-set/baseline.json` | **NOT MET** (vacuously true) | `baseline.json` is `{"version":1,"limits":[]}`. `CuratedGoldenSetTest.everyCuratedGoldenFileMeetsTheCommittedBaseline` runs the 735 items and passes because there is nothing to check (`data/golden-set/README.md:58` still says "there are no real items yet"). The run `verify.sh` writes to `screenwise-core/target/golden-set/golden-set-report.md` (CI keeps it as the `unit-reports` artefact): verdict accuracy 573/735 (78%), 162 verdict mismatches, 356 mismatches counting categories; `ALL/ALL` precision 0.66, recall 0.63, resolution 0.84, false-allow rate 0.42, false-block rate 0.04. Detail in section 3.1. |
| 2 | Engine p99 under 5 ms and API p99 under 50 ms on the benchmark profile (T-038) | **MET** | Limits: `perf/thresholds.json` (screen 5 ms, API p50 10 ms, p99 50 ms, 0 errors), pinned by `PerfThresholdsTest.theCommittedFileStatesThePhaseOneTargets`. Engine: `EngineSnapshotScaleTest.aHundredCodePointNameScreensWithinFiveMillisecondsAtP99` asserts p99 under 5 ms in every `verify`; JMH `PerfGate` (`./scripts/perf.sh engine`) measured whole-engine p99 0.17 to 0.19 ms over four runs on the owner's laptop (design 14, section "Measured"). API: the full profile ran on CI run 36646077105 (sustained p50 4.1 ms, p99 7.7 ms; burst p50 2.5 ms, p99 7.2 ms; 0 of 4,800 failed); the burst phase (50/s for 60 s) is repeated by every CI `e2e` job through `e2e/load/load.mjs`, most recently run 36772578999: p50 3.87 ms, p99 8.93 ms, 0 errors of 3,000. Caveat: engine numbers are from a laptop, not the CI runner class (T-038 follow-up 1, a human-owned `perf.yml`). |
| 3 | Lexicon change live within 5 minutes without restart, proven by a Playwright spec (T-032) | **MET** | `e2e/tests/api/reload.spec.ts` "a lexicon change is live within minutes after postgres restarts, and the app was not restarted": restarts Postgres, writes a synthetic term and version, asserts BLOCK under the higher lexicon version with `elapsedMs < 120_000` and an unchanged `loadedAt`. Passed on `main` in CI run 36772578999, job 110082406894 (test 16 of 99). Unit side: `SnapshotReloaderTest` (18), `VersionListenerTest` (6), `SnapshotRefreshTest` (4). |
| 4 | No screened text in logs at INFO or above, proven by a Playwright spec over the collected app log (T-037) | **MET** | `e2e/tests/api/redaction.spec.ts` "a marker screened, deep-reviewed and resolved in the console reaches no INFO+ log line and no metric label" reads the prof-test container log and the Prometheus scrape; passed in job 110082406894 (tests 14 and 15). Unit side: `RedactedTest` (`toStringCountsCodePointsAndNeverPrintsTheText`, `refusesToBeWrittenAsJson`). |
| 5 | Cross-tenant access impossible, proven by a Playwright spec (T-036) | **MET** | `e2e/tests/api/security.spec.ts` "client A cannot read client B's decision: 404, not 403 (also screen.spec.ts)" and `screen.spec.ts` "missing token is 401; client B cannot read client A's decision", "a BLOCK is 409 and another client's decision is 404; neither is queued": passed in job 110082406894 (tests 64, 68, 69). Unit side: `DecisionControllerTest.anotherClientsDecisionIs404`, `ApiTokensTest` (17), `ApiAccessTest`. |
| 6 | CI `build` and `e2e` both required and green on `main`; `./scripts/e2e.sh` under 10 minutes | **MET** | Ruleset `main` (id 23943426, active) requires status checks `build` and `e2e`: `gh api repos/{owner}/{repo}/rulesets/23943426`. Green on `main`: runs 36789283774 (cef9409, the audited head), 36772578999 (159ca4c), 36770234272 (a3fcf41), 36719547481 (9ca3899), 36680309519, 36660922467. The `End-to-end` step, which also scans the image and runs prof-staging: 7 min 17 s (job 110074452135), 8 min 43 s (110082406894), 9 min 24 s (110138075965), 9 min 27 s (109900838385) on a 2-vCPU runner. Under 10 minutes, with a thin margin (section 4). The comment in `.github/workflows/ci.yml:50-51` still says `e2e` is "meant to be" required; stale, human-edited file. |
| 7 | Shadow-mode deployment guide and container image exist (T-039) | **MET** (human review open) | `Dockerfile` (non-root, `JAVA_TOOL_OPTIONS`, CycloneDX SBOM at `META-INF/sbom/application.cdx.json`), `docker-compose.staging.yml`, `deploy/staging/nginx.conf`, `docs/runbook/deploy.md`, `docs/runbook/configuration.md` (checked both ways by `ConfigurationReferenceTest`), `docs/api/shadow-mode.md`. Grype scan and the `@staging` spec (5 tests) run in every CI `e2e` job; run 36691116577 proved the scan fails on a deliberate critical. T-039's last criterion, "runbooks reviewed by a human, who also confirms the shadow-mode console decision", is open: it is section 8, items 1 and 2. |
| 8 | Gate report merged by a human (T-040) | Pending | This PR. |
| 0 | Phase 0: "H-006 answered" | **NOT MET** | `docs/design/15-delivery-risks.md`, "Open questions": 7 of 9 answered on 2026-09-25. Open: (a) a real group-name corpus (one can be sourced; what to collect is being specified; needed by the Phase 3 model, not Phase 1); (b) the restricted-names approval chain beyond "the owner together with Claude", which ADR 0006 (amended) only partly resolves. `H-006` is `todo`. Recommendation in section 8, item 4. |

## 3. Quality audit

### 3.1 The golden set, in numbers

`./scripts/verify.sh` on `main` (`cef9409`) ran all 735 curated items through the engine built from the repository's data (lexicon 1, policy 1, no model). Aggregates only; item ids and texts are never printed here.

| Row | Items | Precision | Recall | Resolution | False allow | False block |
| --- | --- | --- | --- | --- | --- | --- |
| ALL / ALL | 735 | 0.66 | 0.63 | 0.84 | 0.42 | 0.04 |
| ALL / en | 217 | 0.87 | 0.71 | 0.88 | 0.35 | 0.04 |
| ALL / af | 143 | 0.58 | 0.56 | 0.79 | 0.54 | 0.07 |
| ALL / zu | 122 | 0.65 | 0.57 | 0.80 | 0.30 | 0.08 |
| ALL / xh | 106 | 0.67 | 0.56 | 0.75 | 0.39 | 0.00 |

Expected-by-observed verdicts over all items: of 515 expected BLOCK, 427 blocked, 46 went to REVIEW and 42 were allowed; of 130 expected ALLOW, 99 allowed, 25 went to REVIEW and 6 were blocked; of 90 expected REVIEW, 47 resolved as REVIEW, 29 were allowed, 14 blocked. By category, `RESTRICTED_NAME` recall is 1.0 (11 of 11), `INSULT` precision is 0.20 (107 false positives, mostly from other categories' terms carrying the insult label), `HARMFUL_ACCUSATION` recall 0.19 and `SEXUAL` recall 0.40.

Reading: the false allows (42 BLOCK and 29 REVIEW items answered ALLOW) are almost entirely lexicon gaps. The lexicon holds 1,592 rows across 15 files and 432 restricted names, every one marked unreviewed; the vocabulary activated in PR #66 is 641,484 tokens and, as the answered T-044 inbox item recorded, coverage also lets through hateful names made of ordinary words. The false blocks are low (0.04). These are the numbers a shadow deployment would start from; they improve only through H-002 and H-005 review, which no agent task can do (ADR 0006).

### 3.2 `./scripts/verify.sh`

Passed on this branch (2 min 23 s): `tasks.py validate`, compile with `-Werror`, Error Prone and NullAway, Spotless, 7,694 core tests and 651 app tests with 0 failures and 0 skipped, JaCoCo (core 0.90 line / 0.85 branch, app 0.80 / 0.70; never lowered since the scaffold commit `45a71ab`, `jacoco.check.skip` removed from the app in `8e28384`), ArchUnit, the curated golden set, data validation. No `@Disabled`, no unconditional `test.skip`, `test.only` or `test.fixme`; the nine conditional skips in `e2e/tests` are stack guards with reasons, and `hasProfTestDb` throws rather than skipping when prof-test is targeted but unreachable. One `@SuppressWarnings("unchecked")` without a comment (`JdbcLexiconEditStoreTest.java:87`); every other suppression states its reason. No `TODO` or `FIXME` in sources. Dependabot is configured and has no open PRs.

### 3.3 Five sampled PRs

| PR | Task | Finding |
| --- | --- | --- |
| #57 | T-033 screen endpoint | Every criterion proven: `ScreenContractTest` (54 cases, asserts no input, term, entry id or evidence in any body), `screen.spec.ts` full-shape test per golden item, `openapi.spec.ts` exact equality with the committed document, thin-controller ArchUnit rule with a failing fixture. |
| #61 | T-038 latency | Engine p99 gated in `verify`; API burst gated in every CI e2e run; thresholds pinned. Weak: the 180 s sustained phase, `PerfGate` and the fork-spread check ran once or by hand (section 4); the repeatability criterion was narrowed to fork medians at or above 1 µs, disclosed in the task file. |
| #42 | T-036 API security | 17 token tests, tenancy, 429 with `Retry-After` and recovery, 413 declared and streamed, actuator lock-down all proven in unit and e2e. Bookkeeping: criterion 3 stayed unticked though its inbox item was answered on 2026-09-27; ticked in this PR. |
| #35 | T-032 hot reload | Proven by `SnapshotReloaderTest`, `VersionListenerTest`, `BackoffTest` and `reload.spec.ts`. Weak: p99 during a rebuild (`e2e/load/p99.mjs`) was measured by hand only. |
| #56 | T-026 engine | Synthetic golden set (exact), evasions, snapshot-swap concurrency, p99 and heap bound proven. The curated run's criterion is the vacuous baseline of criterion 1b. |

All 40 test classes the five PR bodies name exist today. Dependencies added in the window (Prometheus and OTel bridges, OAuth2 resource server, Caffeine, JMH test-scope, CycloneDX plugin) are each justified in their PR body. JMH is test-scope in core without an ADR; the core rule targets runtime libraries, so this is noted, not a breach.

### 3.4 SKELETON markers and hard rules

Zero `SKELETON` markers remain in `screenwise-core/src`, `screenwise-app/src` and `e2e/tests`. `SkeletonMarkersTest.everyMarkerNamesATaskThatIsNotDoneYet` scans all three roots against task status and fails on a done or missing task or a malformed marker (T-041); `SkeletonMarkerScanTest` proves each failure mode.

Every gap the skeleton gate (section 2.2) listed is closed: signals separate from verdicts (`CoreArchitectureTest.stagesNeverDependOnVerdicts`), hot path never waits on the database (`AppArchitectureTest.requestPathNeverWaitsOnTheDatabase` plus `writer.spec.ts` with Postgres paused), migration checksums (`MigrationChecksumTest` over 19 migrations), thin controllers (`AppArchitectureTest.controllersAreThin`), redaction over the container log (`redaction.spec.ts`). Also enforced: core purity and its library allowlist (`CoreArchitectureTest.coreIsPureJava`, `coreDependsOnlyOnNamedLibraries`), no Spring context or Testcontainers tests (`CoreTestLayerTest`, `AppTestLayerTest`), restricted-name determinism (`CoreArchitectureTest.restrictedNamesAreDeterministic`; `DeepReviewServiceTest.aRestrictedNameHitNeverReachesTheProviderEvenUnderReview`), LLM failure to ESCALATED (`DeepReviewServiceTest.aFailingProviderDegradesToEscalatedNeverAllow`), the `e2e` profile only on prof-test (`TestProfileGuardTest`), bounded JWKS fetch (`ApiKeysTest`), versions on every decision (schema `NOT NULL`, `ResultCacheTest`, `policy.spec.ts`).

Still review-only, as the skeleton gate accepted: secrets and commit or PR text hygiene, push and merge discipline, app dependency additions, prose-doc truth, Compose project names. New small gap: `jacoco.check.skip` (and Spotless's skip property) can be set with `-D`; the Maven enforcer guards only `errorprone.extraArgs` (T-050).

### 3.5 Design docs and module `CLAUDE.md` files

Checked by grep against code: all eight app feature packages, every class the module files name, endpoints and scopes against `03-api.md` and `docs/api/openapi.yaml`, 13 tables against the migrations, ports of the three Compose projects, the commands table in the root `CLAUDE.md`. The T-034 "durable queue" line and the T-042 one-step exception are gone. Drift found (fixed by T-050 unless marked otherwise):

| Where | Claim | Reality |
| --- | --- | --- |
| `docs/adr/0009-icu4j-confusable-folding.md`, `docs/adr/README.md` | status `proposed` | ICU4J is core's one runtime library, allowlisted and relied on since T-020. **Owner accepts or rejects** (section 8, item 5). |
| `docs/standards/security.md:5-6` | console uses OIDC login with five roles; "integration tests prove cross-tenant reads fail" | Form login with three roles until Phase 2; the proof is Playwright and unit tests (ADR 0007). |
| `docs/design/13-privacy-security.md:8` | retention "proposed 12 months" | Owner set 24 months on 2026-09-26 (`docs/runbook/configuration.md`, `docs/api/shadow-mode.md`). |
| `docs/design/README.md:24-33` | decisions table ends at ADR 0008 | ADRs 0009 to 0011 and `prof-staging` missing. |
| `screenwise-core/CLAUDE.md:11` | four stage packages plus `engine` | `data` and `taxonomy` packages unplaced. |
| `docs/design/08-restricted-names.md:14` | rules "exact, contains, contains-with-qualifier" | Enum is `EXACT`, `CONTAINS_WORD`, `CONTAINS_WITH_QUALIFIER`. |
| `e2e/README.md:20,35` | `perf/` paths read as under `e2e/` (line 35 sits in a table of `e2e/`-relative paths) | They are at the repository root. |
| `data/golden-set/README.md:58` | baseline empty because "there are no real items yet" | 735 items exist (T-049). |
| `.github/workflows/ci.yml:50-51` | `e2e` "meant to be" required | It is required by the `main` ruleset. **Human edit** (workflow files). |

## 4. Debt worth paying before Phase 2

| Debt | Why now | Owner |
| --- | --- | --- |
| Golden-set baseline has no limits; recall 0.63, false-allow 0.42 | Nothing stops a lexicon or engine change from regressing the set; the exit criterion is vacuous | **T-049** (ratchet limits, triage by cause); H-002, H-005 for the data |
| Every lexicon and restricted-name row is unreviewed; the production importer refuses them by design (`DataImport` `UNREVIEWED` rule) | Shadow mode on real traffic cannot start on `data/` as it stands | H-002, H-003 (human) |
| Two open inbox items decide engine behaviour (T-022: GS-EV-0006 and LEX-en-0022 tolerance; T-047: whether marks are significant) | Both change golden verdicts; T-049's limits should be set after them or re-ratcheted | Owner (section 8, item 6) |
| Docs drift in section 3.5; missing `-D` skip guards; one uncommented suppression | Definition of done says docs describe the code | **T-050** |
| Timing and scale tests take about 78 s of the 87 s core suite and are in `verify --fast`; `LexiconMatcherTimingTest` and `VocabularyIndexScaleTest` figures land nowhere | Inner loop; measurements lost (T-026 follow-ups 1 and 2) | **T-051** |
| `End-to-end` CI step at 7 to 9.5 minutes of a 10-minute criterion, on a 2-vCPU runner with image build, Grype and prof-staging inside it | One more spec family or a slower runner breaks the criterion | T-039 follow-up 3 (cache the image build; scan in its own step): human-edited workflow |
| Engine benchmark never ran on the CI runner class; sustained load phase ran once (run 36646077105) | Latency evidence is laptop plus one CI run | T-038 follow-up 1: `perf.yml`, human-edited |
| jackson-databind High (GHSA-q4xh-88c3-wmh7) in the shipped image, fixed upstream | Dependabot's Spring group should bring it; if not, override the managed version | T-050 checks; Dependabot |
| `lexicon_entry.created_by` rule for imports and the importer reverting console-activated drafts (T-042 follow-up 1, T-031 follow-up 3) | Matters the first time the console and the importer touch the same database | Phase 2 console tasks |
| `GET /v1/decisions/{id}` has no rate limit (T-036 follow-up 1); flaky-once `DecisionWriterTest` (fixed in T-039) | Small; watch | Phase 2 API task |

## 5. Inputs for `/plan-phase 2`

### 5.1 Open inbox items

| Item | From | Blocks |
| --- | --- | --- |
| Can a lexicon entry say its marks matter? (A keep mark-free matching, B `marks_significant` column, C REVIEW for flagged entries; recommended A, then B on a real collision) | T-047, 2026-09-29 | Nothing today; B is a lexicon format change for Phase 2 |
| Fuzzy matching: GS-EV-0006's label (REVIEW vs BLOCK) and LEX-en-0022's tolerance (0 or 1) | T-022, 2026-09-27 | Nothing today; changes one golden verdict; set before T-049's limits |
| H-006 open questions: the corpus; restricted-names approval chain | H-006, 2026-09-19 | Phase 0 exit; Phase 3 model |

### 5.2 Phase 2 backlog, by theme (source in brackets)

Beyond the ROADMAP's Phase 2 exit criteria (Anthropic provider behind the interface, ESCALATED on every failure mode, console OIDC, replay and diff, restricted-name editing, random audit, prompt-injection cases):

- **Console and OIDC:** Keycloak login with role mapping, login throttling, session cap, htmx-aware session expiry (T-013, T-036, T-039, T-046); stable OIDC subject for `created_by` (T-042); fixed host behind the proxy (T-039); queue polish: refresh re-blurs revealed text, `htmx:responseError` (T-013); bidi characters shown safely (T-020); retention-hashed items say so (T-030); queue priority is never set (T-035); appeal reason onto the open queue item (T-035); policy-profile page under the immutable-version constraint (T-043); lexicon editing and console import (T-031, T-042); de-duplicate queue items per client by normalised text (T-048); show and store verified-owner skips (T-023).
- **Deep review and LLM:** provider timeouts and circuit breaker (`security.md`); `mode=async` and webhooks for human outcomes (T-012, T-035); do not send lexicon entry ids to the provider, or record the acceptance in design 06 (T-021, ROADMAP); rationale schema and enforced no-quoting (T-012, T-035); similar past decisions and taxonomy in the request (T-012); `deep_review.output` retention (T-030); redaction spec over the provider path and LLM metrics (T-037).
- **API:** `read` rate-limit kind (T-036); multi-instance limits (T-039); verified-owner claim field bound to the client (T-023, T-033, T-043) and its cache key (T-023); stable OpenAPI operation ids, taxonomy caching and appeal length documented (T-033, T-035); `at+jwt` and a token-lifetime cap (T-036); one outward score for SEVERE blocks so scores are not a probing oracle (T-022, T-048).
- **Persistence:** production role split, Flyway as owner, per-operator roles (T-030, T-043); exemplar retention (T-030); salt key id in the hash format (T-030); importer: retire by import, never revert console decisions, record creators, byte cap (T-031, T-042, T-039); writer WARN rate-limit and metric (T-034); Flyway timeout on its own data source (T-034).
- **Engine and data:** tune `DERIVED_SCORE`, `FUZZY_SCORE` and limits with H-005 (T-026); restricted-name spellings in the mark-free reading (T-023); fuzzy on the mark-free reading (T-047); `marks_significant` if the inbox answer is B or C (T-047); one shared primary normaliser across the loaders and the validator (T-047); validator findings in the importer's report (T-024, T-031); stop words and emoji as vocabulary (T-024); Stats SA place names, Wikidata without native label, Hunspell affix expansion (T-044); normaliser gaps: mixed script, separator symbols that are also leet, tripled digits, blank letters, NFKD length bound (T-020, T-022); near misses on benign words for language files (T-048); Phase 3: exemplar stage, rule 4 by ADR, model metrics.
- **Ops:** span scrubber before any exporter, with the hosting target (T-037, T-039); hosting target itself (section 8); ECS field names (T-037); Grype pin has no bot (T-039); image scan in its own SHA-pinned step, `perf.yml`, `claude-review.yml.disabled` hygiene, `--strict-checksums`, `Dockerfile` using `./mvnw`: all human-edited paths (T-001, T-002, T-038, T-039).

## 6. Changes made in this PR

- This report.
- Three proposed tasks: **T-049** golden-set baseline limits and mismatch triage; **T-050** Phase 1 housekeeping (docs drift, build guards, the suppression comment, the jackson check, ADR 0009 status on the owner's word); **T-051** timing and scale tests out of `verify --fast`, with their measurements kept. `docs/plan/ORDER.md` lists them after the gate.
- `docs/plan/tasks/T-036-security.md`: criterion 3 ticked; its inbox item was answered on 2026-09-27 and ADR 0010 is accepted.
- `docs/plan/tasks/T-040-phase-1-gate.md`: plan, first criterion ticked, follow-ups.

No code changed. Nothing under `data/` changed.

## 7. Risks

- **Data is still the whole critical path.** The engine is measured on drafts nobody has reviewed. Until H-002, H-003 and H-005 are worked, the golden-set numbers are a measure of the drafts, not of the product, and the importer refuses the data for production by design.
- **The shadow client sees provisional ALLOWs.** The owner chose "allow provisionally" for REVIEW (H-006); with resolution 0.84 and false-allow 0.42 on the golden set, a shadow deployment should be read as a data-collection exercise, not a filter.
- **Two engine decisions are parked in the inbox** (T-022, T-047). Each changes verdicts; T-049's ratchet must be set after them, or reset when they land.
- **CI time margin is thin** for the 10-minute e2e criterion, and the workflow files can only be edited by a human.
- **Hosting target not chosen**; the image and runbook are provider-neutral, so nothing is blocked, but the span scrubber and OIDC redirect host wait on it.

## 8. Decisions for the owner

Each has a recommendation, which applies on merge unless you change it here.

1. **Runbooks** (`docs/runbook/deploy.md`, `configuration.md`, `docs/api/shadow-mode.md`): reviewed by merging this report, which closes T-039's last criterion. Recommendation: yes.
2. **Shadow mode without console users and with `/admin` unrouted** (T-039). Recommendation: yes, as the skeleton gate proposed; OIDC lands in Phase 2.
3. **Accept this gate as PASS WITH CONDITIONS** knowing the golden-set numbers in 3.1. Recommendation: yes, with T-049 first and the data tasks worked in parallel with Phase 2 planning. Not merging is a FAIL.
4. **H-006:** mark it done by recording in `15-delivery-risks.md` that the corpus is a Phase 3 input with a sourcing spec to follow, and stating the restricted-names approval chain (recommendation: owner approves each row in the PR, legal confirms the basis column before production, as ADR 0006 amended implies). Or leave it open and say when.
5. **ADR 0009 (ICU4J):** accept; the library has been core's one runtime dependency since T-020 and is allowlisted. T-050 flips the status on your word in this PR's review.
6. **Inbox answers** for T-022 (GS-EV-0006, LEX-en-0022) and T-047 (marks). Recommendations are in the items; T-049 sets its limits after your answer.
7. **Hosting target** for shadow mode (T-039 follow-up 6). Nothing blocks on it today.

## Sign-off

Merging this report is the owner's sign-off that Phase 1 passes with the conditions above, that T-049 runs first, and that `/plan-phase 2` may start.
