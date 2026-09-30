# Testing strategy

Tests are the contract between humans and agents here. An agent's claim that something works counts only when a test shows it. There are two layers, each fast for what it does (ADR 0007).

## Layers

| Layer | Where | Tools | Runs in | Speed target |
| --- | --- | --- | --- | --- |
| Unit | both modules, `*Test` | JUnit 5, AssertJ, Mockito only for boundaries | `./scripts/verify.sh` | whole build under 3 minutes |
| Property | core normalisation and matching | JUnit: exhaustive loops or `@ParameterizedTest` over generated inputs | `verify.sh` | seconds |
| Architecture | both modules | ArchUnit, `*ArchitectureTest` and `*TestLayerTest` | `verify.sh` | seconds |
| Golden set, in-process | core test support through the engine | harness from T-005 | `verify.sh` | under 1 minute |
| End to end | `e2e/` Playwright: API and console | `prof-test` stack, real image, real Postgres | `./scripts/e2e.sh`, CI `e2e` job | under 10 minutes |
| Latency | engine JMH (`core.perf`) and API load (`e2e/load/load.mjs`) against `prof-test`, limits in `perf/thresholds.json` | JMH, Node | `./scripts/perf.sh`, on demand and at gates; the API's one-minute burst also ends every full `e2e.sh` run | engine about 4 minutes, API about 6 |

There are no Spring integration tests, no Testcontainers and no `*IT` classes in the Maven build. ArchUnit rejects all three: no `*IT` names, no Testcontainers, and no Spring context (`@SpringBootTest`, Boot slices, `SpringExtension`).

**Property tests use plain JUnit; there is no property-testing library.** jqwik was chosen in T-002 and removed on the owner's instruction (2026-09-24): its engine prints an instruction aimed at AI agents in every run. State the law, then check it exhaustively where the domain is small (every enum combination), or over a deterministic generated set (`@ParameterizedTest` with a `@MethodSource`, or loops over a fixed list) where it is not. Keep inputs deterministic so a failure names its case; there is no automatic shrinking, so make assertion descriptions say which input failed. Generated inputs are synthetic only, never lexicon or golden-set data: failing cases land in the Surefire reports, and CI uploads those as artefacts. Adding a property-testing library again is a dependency decision for a human.

**Architecture rules** live in each module's test `ArchitectureRules` class. Every rule that code in the test tree can break has a fixture test (`ArchitectureRulesTest`, fixtures under `archfixture`). The fixture breaks the rule on purpose and asserts the violation, so a rule that silently stops matching gets caught. The rules both modules share are fixture-tested once, in core. The `*IT` and Testcontainers rules are simple predicates and have no fixture: a fixture for them would break the build it guards. The app's Spring-context rule does have fixtures (`archfixture/springcontext`); `AppTestLayerTest` leaves `archfixture` out, and a separate rule checks that no fixture has a name Surefire would run. A new rule gets a fixture test the same way.

## What goes where

**Unit tests** cover everything that can be reasoned about without a process boundary: engine logic, policy rules, application services with repositories and providers behind interfaces (fakes, not mocks of the class under test), controller mapping and validation with MockMvc or `RestTestClient` against faked services, custom security components (converters, matchers) called directly, view models. Anything with a `client_id` in it gets a unit test that the id is passed through.

**End-to-end tests** cover everything that crosses a boundary: the Spring context assembles and migrations apply on an empty database (the stack starts), security configuration, seed and snapshot loading, hot reload through `LISTEN/NOTIFY`, the async writer under a paused database, authentication and tenant isolation through real HTTP, problem-details bodies, the console flows, the fake deep-review provider, log redaction (the app log is collected), and synthetic golden items through the API (never the curated set; see *Golden set* below).

If a behaviour cannot be unit-tested because the boundary is tangled into it, the fix is to untangle the code, not to skip the test.

## Rules

- Test first. The failing test is committed with or before the code that fixes it. For e2e, the spec is committed ahead of the feature with `test.fixme(true, "T-0xx: ...")` and the task removes the fixme.
- A test must be able to fail: no assertion-free tests, no mocking the class under test, no `Thread.sleep` (use Awaitility in Java, `expect.poll` in Playwright).
- Deterministic: inject clocks and random sources, fix seeds, no dependence on order. E2e specs that mutate state use unique synthetic terms.
- Test data uses synthetic tokens only (`zzbadword`, `zzslur`, `zzmild`, `zzbrand`, obfuscations). See `sensitive-content.md`.
- Coverage gates: core 90% line and 85% branch, app 80% line and 70% branch. Coverage is a floor; reviewers look for missing behaviours.
- A production bug or reviewer-found defect gets a regression test at the lowest layer that can catch it.
- Console specs locate elements by label, role or `data-testid`, never CSS classes; templates carry `data-testid` on anything a test needs.

## What must always be covered

- Unicode: empty, 100 code points exactly, 101, surrogate pairs, combining marks, zero-width characters, right-to-left marks, mixed scripts, emoji sequences.
- Normalisation: idempotence, bounded candidate count, offset map back to the original text.
- Matching: match modes, allow-phrases, fuzzy limits, the innocent-word traps.
- Policy: threshold boundaries, rule order, strictest-verdict-wins, the uncertainty rule.
- Concurrency: snapshot swap during screening; cache invalidation on version change.
- API (e2e): validation limits, problem details, idempotency, per-client authorisation, no matched terms in any response.
- Failure (e2e): database paused, provider timeout or malformed output; the system degrades as the design says.

## Golden set

The golden set in `data/golden-set/` is human-curated. The harness (`core.testsupport.goldenset`, T-005) reports precision, recall and F1 by category and language, and resolution, false-allow and false-block rates by language, and fails the build when a metric crosses a limit in the committed baseline. The synthetic examples are gated by exact match (`assertNoMismatches`) instead. `HttpScreener` runs the same items against a base URL. In `verify` the set runs in-process through the engine: the synthetic examples on the example data (`SyntheticGoldenSetTest`, exact match) and every file under `data/golden-set/` on the repository's curated data (`CuratedGoldenSetTest`, at `baseline.json`, report in `screenwise-core/target/golden-set/`). The curated set never runs through the API in e2e: screened text would land where CI publishes it or keeps it, in DEBUG stack traces of the published log (a database error can carry a row's values), in Playwright traces, which record request bodies and are kept on failure, and in the stack's decision rows (`sensitive-content.md`, rule 3). Only synthetic items may go through `HttpScreener` against a stack. Agents may add synthetic-token cases for engine mechanics; only humans add real-language cases.
