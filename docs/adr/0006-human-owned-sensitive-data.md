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

## Amendment, 2026-09-25: restricted names may be drafted by agents (owner)

Restricted names are not offensive content. They are names of institutions, regulated terms and protected marks, and each has a public legal basis that can be checked. The owner is the list's owner (H-006) and chose supervised drafting for it:

- An agent may add **`DRAFT`** rows to `data/restricted-names/restricted-names.csv`, each drawn from a public legal source: a statute, a gazetted regulation, or a public register such as a trademark or company register. The source is cited in `legal_basis`, precisely enough for the owner to check it.
- An agent never drafts an entry from model knowledge alone, never sets `ACTIVE`, and never edits an `ACTIVE` row.
- **The owner is the approver.** Setting a row to `ACTIVE` is the owner's act, in a reviewed PR. The row's `owner` column names the owner's role.
- Everything else in this ADR stands. The lexicon and the golden set remain human-authored, and restricted-name matching remains deterministic and never goes to an LLM.

How we would know this was wrong: drafted entries are often rejected, or have to be corrected after they go ACTIVE. In that case, go back to the owner drafting every entry.

