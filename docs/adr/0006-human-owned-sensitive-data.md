# 0006. Sensitive data is human-owned; agents build tooling only

- Status: accepted, amended 2026-09-26
- Date: 2026-09-19
- Deciders: Rakheen (owner), Claude (design)

## Context

Lexicon quality decides product quality, and the content is offensive, culturally specific and in places legally actionable. LLM-generated term lists for South African languages are unreliable and would be unaccountable.

## Options considered

1. **Agents seed the lexicon from model knowledge.** Fast; wrong in ways nobody can audit, weakest exactly where the product must be strongest.
2. **Humans and native-speaker consultants own all real content; agents build formats, loaders, validators and the admin tooling.**

## Decision

Option 2. Everything under `data/` with real-language content is authored by named humans through PRs. Agents use synthetic tokens in code and tests. `docs/standards/sensitive-content.md` is binding.

## Amendment (2026-09-26, owner)

Supervised drafting is allowed. An agent may draft real rows into `data/lexicon/`, `data/restricted-names/`, `data/benign-vocab/` and `data/golden-set/` when a task says so, under these conditions: every drafted row's provenance reads `LLM draft (<model>), <date>, unreviewed`; the PR is opened by the agent and approved by a named human, which is the two-person rule applied in the repository; SEVERE rows and every legal basis carry a note asking for a second human; the agent states in the PR which languages it is confident in and which it is not. The owner chose this because a starting point the consultants correct is faster than a blank page, and because the loaders, importers and validators need real rows to be proven. Unsupervised generation, and drafts that skip the PR, stay forbidden. The hygiene rules in `docs/standards/sensitive-content.md` (no real terms in code, tests, logs, commit messages or PR text) are unchanged.

## Consequences

Human data tasks (`H-` tasks) sit on the critical path and must start in week one. Engine tests stay clean and publishable. The golden set becomes the shared contract between linguists and engineers.

## How we would know this was wrong

Human data tasks stall the build for weeks; that happened by 2026-09-26, and the amendment above is the supervised, consultant-reviewed drafting this clause foresaw. It would be wrong again if drafted rows reached production without a human having read them.
