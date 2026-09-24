# 0004. Admin console is server-rendered with Thymeleaf and HTMX

- Status: accepted
- Date: 2026-09-19
- Deciders: Rakheen (owner)

## Context

The admin console needs a review queue, lexicon editing with approval, replay and diff, and metrics. It is an internal tool built mainly by agents.

## Options considered

1. **React single-page app.** Richer interactions; a second toolchain, build and test stack.
2. **Thymeleaf with HTMX fragments.** One language, one build, end-to-end tests in the same suite; less client-side polish.

## Decision

Thymeleaf templates with HTMX for partial updates, served by `screenwise-app`. No JavaScript build. HTMX and any CSS are vendored as static resources with pinned versions.

## Consequences

Agents work in one stack and can test screens with MockMvc and HtmlUnit or Playwright. Highly interactive views (large diff tables) need care with pagination and fragments.

## How we would know this was wrong

Reviewers report the console slows them down in ways server rendering cannot fix.
