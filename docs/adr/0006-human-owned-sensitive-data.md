# 0006. Sensitive data is human-owned; agents build tooling only

- Status: accepted
- Date: 2026-09-19
- Deciders: Rakheen (owner), Claude (design)

## Context

Lexicon quality decides product quality, and the content is offensive, culturally specific and in places legally actionable. LLM-generated term lists for South African languages are unreliable and would be unaccountable.

## Options considered

1. **Agents seed the lexicon from model knowledge.** Fast; wrong in ways nobody can audit, weakest exactly where the product must be strongest.
2. **Humans and native-speaker consultants own all real content; agents build formats, loaders, validators and the admin tooling.**

## Decision

Option 2. Everything under `data/` with real-language content is authored by named humans through PRs. Agents use synthetic tokens in code and tests. `docs/standards/sensitive-content.md` is binding.

## Consequences

Human data tasks (`H-` tasks) sit on the critical path and must start in week one. Engine tests stay clean and publishable. The golden set becomes the shared contract between linguists and engineers.

## How we would know this was wrong

Human data tasks stall the build for weeks; then consider supervised, consultant-reviewed drafting, never unsupervised generation.
