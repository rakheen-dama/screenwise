# Roadmap

Source: `docs/design/15-delivery-risks.md`. Durations are for a small human team steering agents; agent throughput will usually beat them, human inputs usually will not.

## Phase 0: Foundations

**Goal:** a green, guarded build; the shared vocabulary of types; data formats people can start filling in.

**Exit criteria**
- CI `build` green on `main` with the wrapper, formatter, static analysis, ArchUnit and coverage gates active (T-001, T-002).
- `./scripts/doctor.sh` passes on a developer machine; `prof-dev` starts with extensions present, nothing installed by hand (T-006).
- Taxonomy and core value types merged (T-003).
- Data file formats documented, loadable and validated; synthetic fixtures in place (T-004).
- Golden-set format and metrics harness merged (T-005).
- Human tasks H-002 to H-005 started, with owners and dates; H-006 answered.

## Phase 1: Deterministic service

**Goal:** `POST /v1/screen` answering from lexicon, restricted names, vocabulary coverage and policy, fast and observable, running in shadow mode for a first client.

**Milestone: walking skeleton (T-010 to T-015, ADR 0008).** Every deployable unit and seam exists in thin form: engine, schema with hot reload and async writer, the three endpoints with a fake deep-review provider, the console with login, queue and lexicon add, the image, `prof-test` and the Playwright suite in CI. Checked by the skeleton gate report (T-015) merged by a human. Only then do the thickening tasks start.

**Exit criteria**
- All Phase 1 tasks merged; golden set passes at the baselines committed in `data/golden-set/baseline.json`.
- Engine p99 under 5 ms and API p99 under 50 ms on the benchmark profile (T-038).
- Lexicon change is live on a running instance within 5 minutes without restart, proven by a Playwright spec (T-032).
- No screened text in logs at INFO or above, proven by a Playwright spec over the collected app log (T-037).
- Cross-tenant access impossible, proven by a Playwright spec (T-036).
- CI `build` and `e2e` both required and green on `main`; `./scripts/e2e.sh` under 10 minutes.
- Shadow-mode deployment guide and container image exist (T-039).
- Gate report `gates/phase-1-gate.md` merged by a human (T-040).

## Phase 2: Deep review and admin console

**Goal:** the second call and the human loop. Deep-review endpoint with the Anthropic provider and a deterministic fake; review queue; lexicon and restricted-name editing with two-person approval (two-person activation of new lexicon terms comes earlier, in T-042, to retire the skeleton's one-step exception); replay and diff; audit log; random-audit sampling.

**Exit criteria**
- LLM failure, timeout and malformed output all end in ESCALATED, proven by test.
- A reviewer can clear a queue item, add an allow-phrase from it, see the replay diff and have a second person activate it, end to end.
- Prompt-injection cases in the golden set pass.
- Weekly random audit of auto-ALLOWs is running and reported.

**Carried into planning**
- The deep-review request carries the whole stored decision, signals and evidence included. Since T-021 that means lexicon entry ids and the span of each hit. When the Anthropic provider replaces the fake, send category, severity and span but not entry ids, or record in `06-deep-review.md` that a human accepted sending them. Text plus span plus id tells the provider which substring is which lexicon entry (T-021 security review).

## Phase 3: Learning

**Goal:** exemplar similarity (pg_trgm, pgvector), LLM pre-labelling of the queue, the character n-gram model trained on accumulated labels and served through ONNX Runtime, score calibration, threshold tuning.

**Exit criteria**
- 90% single-call resolution at the agreed error rates on audited traffic.
- Model promotion and rollback are configuration changes, gated by the golden set.
- The Python training pipeline is reproducible from a tagged dataset.

## Phase 4: Depth

**Goal:** remaining official languages in lexicon and vocabulary, the fine-tuned transformer, new text types.

**Exit criterion:** per-language single-call resolution within 10 points of English.

## Standing rules

- A phase starts with `/plan-phase <n>` and a human merging the plan. It ends with `/phase-gate <n>` and a human merging the gate report.
- Human-owned data tasks run in parallel with engineering from week one. They, not the code, are the critical path.
