# Sensitive content standard

This product's raw material is offensive language, some of it legally actionable in South Africa. That needs rules for people and for agents.

## Who owns what

| Content | Owner | Agents may |
| --- | --- | --- |
| Real lexicon entries, variants, severities, allow-phrases (`data/lexicon/`) | Humans with native-speaker consultants | Build tooling, validate format, report problems by entry id; draft rows when a task asks (rule 1 below) |
| Restricted names and their legal basis (`data/restricted-names/`) | Legal owner | Same, with every legal basis marked for legal to confirm |
| Benign vocabulary sources (`data/benign-vocab/`) | Humans choose sources and check licences | Write importers for chosen sources; never scrape on their own initiative |
| Golden set, real-language cases (`data/golden-set/`) | Humans | Add synthetic-token cases for engine mechanics; draft real-language items when a task asks (rule 1 below) |
| Engine, API, admin console, tests, docs | Agents, reviewed by humans | Everything in the task files |

## Rules for agents

1. Do not generate, translate, extend or guess real offensive terms on your own initiative, in any language, for any file. A task may ask for supervised drafting (ADR 0006, amended 2026-09-26): then the rows go only into `data/`, each marked `LLM draft (<model>), <date>, unreviewed`, and the PR review by a named human is the approval. Without such a task, raise the need in `docs/plan/HUMAN-INBOX.md`.
2. Java sources, tests, fixtures, logs, commit messages, PR text and docs use synthetic tokens: `zzbadword` (profanity), `zzslur` (severe hate term), `zzmild` (low severity), `zzbrand` (restricted name), and obfuscations of them such as `zzb4dw0rd`. Design docs may name the handful of mild examples already present; add no more.
3. Never print or log the contents of `data/lexicon/`, `data/restricted-names/` or `data/golden-set/`. Refer to entries by id. Test failure messages from the golden-set harness show ids and categories, not text.
4. Admin console screens blur SEVERE text until a reviewer clicks. Exports of lexicon data are role-restricted and audit-logged.
5. If you come across real offensive content while working (in data files, user reports, logs), do not repeat it in your output. Describe it by category and id.

## Rules for humans

- Lexicon contributions arrive by PR from a named person, with language, category, severity and provenance filled in. Two-person approval applies in the repo exactly as it will in the product.
- Keep the repository private. Treat `data/` as restricted material and the golden set as both sensitive and valuable.
- Reviewer wellbeing matters: rotate people who curate severe content, and do not make it anyone's full-time job.
