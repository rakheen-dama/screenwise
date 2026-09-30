# Recommended task order

The single place to see what to build next and why. **Next up is T-023**; work down the list from there. Done rows say so and name their PR. Task files are the source of truth for scope and dependencies: `depends_on` decides what *can* start (`python3 scripts/tasks.py next --all`), and this file recommends the order among the tasks that can. When they disagree, the task files win; fix this file in the same PR.

See it live with `python3 scripts/tasks.py order`: every task in this order, with its wave, and whether it is ready or what it waits for. `tasks.py next`, `/next-task` with no id, and the unattended loop all pick ready tasks in this order.

Last revised: 2026-09-27 (T-024 done).

## Where we are

| Stage | State |
| --- | --- |
| Phase 0: foundations (T-001 to T-006) | Done |
| Phase 1: walking skeleton (T-010 to T-015) | Done (skeleton gate merged, PR #30) |
| Phase 1: thickening (T-020 to T-039 and T-041 to T-048) | Done; the last, T-044, merged in PR #67 |
| **Phase 1 gate (T-040)** | **Report open in PR #68**, recommendation PASS WITH CONDITIONS; the owner signs off by merging |
| Phase 1 debt after the gate (T-049 to T-051) | Proposed by the gate report; T-049 first. Order below |
| Phases 2 to 4 | Planned by `/plan-phase` after each gate |

## Phase 1 thickening, in recommended order

**How to use this list:** work down it from the top, one task at a time. The next task is the first one below that is not done; `python3 scripts/tasks.py order` marks it `NEXT`. The waves only show which tasks don't depend on each other.

### Wave 1: after the skeleton gate

| # | Task | Model | Why here |
| --- | --- | --- | --- |
| 1 | **T-041** SKELETON marker scan for both modules and e2e | opus | **Done, PR #32.** About an hour. It makes every later task remove the placeholders it completes, so do it first. |
| 2 | **T-020** Normalisation pipeline with multiple candidates | fable | **Done, PR #33** (ADR 0009: ICU4J). Head of the engine chain, the longest path to the Phase 1 gate. Brings an ADR (ICU4J or JDK-only confusables). |
| 3 | **T-025** Policy engine: profiles, rules, thresholds, confidence | fable | **Done, PR #34.** Independent of T-020; unlocks T-043 and feeds T-026. |
| 4 | **T-032** Hot reload hardening | fable | **Done, PR #35** (also created the `sqlWrite` and `composeTest` e2e helpers). Unlocks T-034, and through it T-038 and T-039: the second longest chain. |
| 5 | **T-042** Two-person lexicon activation | opus | **Done, PR #38.** About half a day. Retires the security-standard exception before any real deployment. |
| 6 | **T-030** Schema hardening | opus | **Done, PR #39.** Reuses the `sqlWrite` e2e helper T-032 created. |
| 7 | **T-031** Data importer | opus | **Done, PR #40.** Needed before real data can be loaded outside the test stacks (today only `docker-compose.data.yml` seeds the T-045 drafts, on prof-test). Wait for the inbox answer on lexicon id allocation before running it against a database the console has written to. |
| 8 | **T-037** Observability and log redaction | opus | **Done, PR #41.** Feeds T-039. |
| 9 | **T-036** API security (OAuth2, rate limits, size cap) | fable | **Done, PR #42.** **Human gate:** needs your identity provider and claim names. Start early so the question is asked early. Feeds T-039. |
| 9a | **T-046** Keycloak 26 in the Compose stacks | opus | **Done, PR #43.** Owner's request after T-036 (2026-09-27): Keycloak issues the tokens in prof-dev and prof-test, keys fetched by JWKS (ADR 0010 part 5 approved). |

### Wave 2

| # | Task | Model | After | Why here |
| --- | --- | --- | --- | --- |
| 10 | **T-021** Lexicon matcher: match modes, allow-phrases, spans | fable | T-020 | **Done, PR #44.** Critical path. |
| 11 | **T-024** Tokeniser and benign-vocabulary coverage | opus | T-020 | **Done, PR #46.** Unlocks T-044 (with H-004), the biggest lever on the 90% target, and T-031 follow-up 2. |
| 12 | **T-023** Restricted-name matcher | opus | T-020 | **Done, PR #47.** |
| 13 | **T-034** Decision writer durability, cache, idempotency | fable | T-032 | **Done, PR #49.** **Human gate:** its durability ADR needs your acceptance. Unlocks T-038. |
| 14 | **T-043** Policy profiles as data | opus | T-025 | **Done, PR #51.** |

### Wave 3

| # | Task | Model | After | Why here |
| --- | --- | --- | --- | --- |
| 15 | **T-022** Bounded fuzzy matching for severe terms | fable | T-021 | **Done, PR #52.** Critical path. |
| 15b | **T-047** Lexicon spellings in their derived readings (marks, run-together multi-word terms) | opus | T-021 | From T-021's review. Small, and runs alongside T-022. T-026 waits for it so that the golden-set baselines include marked spellings, which matter for Tshivenda, Sepedi and Afrikaans. |
| 15c | **T-048** Universal lexicon: one file for terms blocked in every language | opus | T-021, T-022 | Owner's request, 2026-09-27. Small. T-026 waits for it because its locale-hint rule must never weaken a universal entry. |
| 16 | **T-044** Benign vocabulary importers for the approved sources | opus | T-024, **H-004** | **Done, PR #67.** Needs H-004 marked done: its source list is merged, so the task can be closed. |
| 16a | **T-045** Starter data drafted by the model for the owner to edit | fable | none (owner's instruction, 2026-09-26) | **Done, PR #36** (ADR 0006 amended). Gave H-002, H-003 and H-005 a starting point: 105 lexicon rows, 18 restricted names, 96 golden-set items, all marked unreviewed. |

### Wave 4

| # | Task | Model | After | Why here |
| --- | --- | --- | --- | --- |
| 17 | **T-026** Complete the engine | fable | T-021 to T-025, T-047, T-048 | **Done, PR #56.** Critical path. Runs every golden-set file at its committed baseline, so H-005 should land around here. |

### Wave 5

| # | Task | Model | After | Why here |
| --- | --- | --- | --- | --- |
| 18 | **T-033** Screen endpoint completion | opus | T-026 | **Done, PR #57.** Critical path. |
| 19 | **T-038** Latency benchmark and capacity profile | opus | T-026, T-034 | **Done, PR #61.** Tests the capacity assumptions (10 requests/s sustained, 50/s bursts). |

### Wave 6

| # | Task | Model | After | Why here |
| --- | --- | --- | --- | --- |
| 20 | **T-035** Decision current state, taxonomy, appeals | opus | T-033 | **Done, PR #62.** Critical path. |
| 21 | **T-039** Shadow mode and deployment | opus | T-036, T-037, T-038 | **Done, PR #63.** **Human gate:** hosting target. Needs the real lexicon and restricted names live (H-002, H-003). |

### Wave 7

| # | Task | Model | After | Why here |
| --- | --- | --- | --- | --- |
| 22 | **T-040** Phase 1 gate review | fable | everything above | **Human gate:** you merge the gate report. |

### After the gate: Phase 1 debt (proposed by the gate report)

| # | Task | Model | After | Why here |
| --- | --- | --- | --- | --- |
| 23 | **T-049** Golden-set baseline limits and mismatch triage by cause | opus | T-026, T-040 merged | First. The curated golden set gates nothing while `baseline.json` has no limits (gate criterion 1b); the triage tells H-002 and H-005 where the gaps are. Set after the T-022 and T-047 inbox answers if they have landed. |
| 24 | **T-050** Phase 1 gate housekeeping: docs drift, build guards, dependency check | opus | T-040 | Keeps the definition of done true before Phase 2 code lands on the docs. |
| 25 | **T-051** Timing and scale tests out of `verify --fast` | opus | T-026 | Inner loop: 78 s of an 87 s suite are timing tests. Any time; cheapest last. |

**Critical path:** T-020 → T-021 → T-022 → T-026 → T-033 → T-035 → T-040, with T-020 and T-021 done; T-047 joins at T-026 off the critical path. The second chain, T-032 → T-034 → T-038 → T-039, joins at T-040, with T-032 done. The critical path is where effort shortens Phase 1.

## Human inputs and when each is needed

| Input | Needed by | Blocks |
| --- | --- | --- |
| **H-004** Benign vocabulary sources | Before T-044 (wave 3) | T-044. The source list is merged, so mark H-004 done. |
| **H-005** Golden set v1 (about 1,000 labelled items) | Around T-026 (wave 4) | Meaningful baselines, and the Phase 1 exit ("golden set passes at the committed baselines"). 96 drafted items exist since T-045; the rest is review and growth |
| **H-002** Seed lexicon (English, Afrikaans, isiZulu, isiXhosa) | Before T-039 (wave 6) | Shadow mode on real traffic, and a meaningful golden-set run. Since T-045 the job is reviewing 105 drafted rows, not authoring |
| **H-003** Restricted names (Claude drafts, you approve) | Before T-039 (wave 6) | Shadow mode on real traffic. 18 drafted rows exist since T-045; legal confirms each basis |
| **H-006** Remaining: a real group-name corpus | Phase 3 (the model) | Nothing in Phase 1 |
| Inbox: lexicon id allocation | Before T-031 runs against a console-written database | T-031's real use |
| T-036: identity provider and claim names | Answered 2026-09-27: Keycloak in the Compose stacks (T-046); production IdP with T-039 | T-039 |
| T-034: durability ADR | When T-034 proposes it (wave 2) | T-034, then T-038 and T-039 |
| T-039: hosting target | When T-039 starts (wave 6) | T-039 |
| T-040: Phase 1 gate report | Wave 7 | Phase 2 planning |

## Keeping this file true

- A PR that changes a task's `depends_on` or adds a task updates this file. `python3 scripts/tasks.py validate`, which runs first in `./scripts/verify.sh` and so in CI, fails when this file misses an open task, names an unknown one, or lists a task before its dependencies.
- `/plan-phase` rewrites it for each new phase.
