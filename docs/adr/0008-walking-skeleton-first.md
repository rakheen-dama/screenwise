# 0008. Build a walking skeleton before thickening any component

- Status: accepted
- Date: 2026-09-24
- Deciders: Rakheen (owner), Claude (design)

## Context

The first backlog was layered: finish the engine, then persistence, then API, then console. Nothing would be deployable until late in Phase 1 and the admin console would not exist until Phase 2. Agents work best when every task plugs into an existing seam with an existing test and deployment.

## Options considered

1. **Layered build.** Each component finished before the next starts; late integration; late discovery of stack problems (Spring Boot 4 on Java 25, hot reload, HTMX).
2. **Walking skeleton.** The thinnest end-to-end slice touching every deployable unit and seam, running on `prof-test` with e2e coverage, then thicken each part.

## Decision

Option 2. Tasks T-010 to T-015 build the skeleton: core engine with thin normalisation (NFKC, case folding and fixed digit folding) and exact whole-word matching on synthetic tokens; schema, snapshot loading, hot reload and async writer; screen, decision and deep-review endpoints with a fake provider; console with login, queue and lexicon add; image, `prof-test`, Playwright and CI; a review. Every deliberately thin piece carries a `// SKELETON: completed by T-0xx` comment, and a test checks that each id names an existing task. T-020 onward thicken the skeleton.

## Consequences

Something deployable exists within the first weeks; stack risks surface early; Phase 2 console work extends screens that exist. The risk is placeholders that never get replaced; the marker check and T-015 guard against it. Since T-041, `SkeletonMarkersTest` scans `screenwise-core/src`, `screenwise-app/src` and `e2e/tests`. Every `// SKELETON: completed by T-0xx` comment and every `test.fixme(true, "T-0xx: ...")` must name a task file whose status is not `done`, so a task cannot be finished while the placeholders it completes remain.

## How we would know this was wrong

The skeleton's shapes keep needing to change as parts thicken, meaning the seams were drawn in the wrong places.

## Amendments

- 2026-09-25 (T-010, owner-approved): the skeleton normaliser gained fixed digit folding as a second candidate, and the skeleton restricted-name matcher all three rules, because the four synthetic golden items that T-010 and T-012 must pass include a leetspeak term and a qualifier rule.
