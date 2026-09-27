# 11. Data model

Postgres holds all state: lexicons, vocabulary, decisions, reviews, exemplars and version history. The in-memory structures used on the hot path are rebuilt from these tables.

| Table | Key columns | Notes | Phase |
| --- | --- | --- | --- |
| `lexicon_entry` | term, variants, languages, category, target_group, severity, match_mode, fuzzy_tolerance, status | One row per offensive term | 1 |
| `lexicon_exception` | entry_id, phrase | Allow-phrases that cancel a hit | 1 |
| `restricted_name` | name, match_rule, qualifiers, legal_basis, owner, review_date, status | Separate from the lexicon, stricter governance | 1 |
| `benign_vocab` | token, languages, kind (name, place, word), source | Loaded into a compact in-memory set | 1 |
| `lexicon_version` | version, created_by, approved_by, change_summary | Incremented on every activated change | 1 |
| `policy_profile` | name, version, rules (JSONB), status | Thresholds and ordered rules | 1 |
| `decision` | id, client_id, text_type, original_text, normalised_text, verdict, confidence, versions, created_at | Partitioned by month | 1 |
| `decision_signal` | decision_id, source, category, target_group, severity, score, evidence (JSONB) | Evidence includes matched entry ids and spans | 1 |
| `audit_log` | actor, action, entity, before, after, at | Append-only | 1 |
| `deep_review` | decision_id, provider, model, output (JSONB), verdict, latency_ms | One row per LLM call | 2 |
| `human_review` | decision_id, reviewer_id, verdict, labels (JSONB), notes, created_at | Several rows when more than one reviewer is required | 2 |
| `review_queue_item` | decision_id, reason, priority, status, assigned_to | Feeds the admin console | 2 |
| `model_version` | name, artefact_uri, metrics (JSONB), status | One active per model slot | 3 |
| `exemplar` | normalised_text, embedding (vector), final_verdict, labels, source_review_id | Indexed with `pgvector` HNSW and `pg_trgm` GIN | 3 |

**Notes**

- Skeleton schema (T-011, migrations under `screenwise-app/src/main/resources/db/migration`): list-valued columns (variants, languages, aliases, qualifiers, exceptions) are `text[]`; allow-phrases stay in `lexicon_exception`. `benign_vocab` also stores each source's `licence`. `decision` stores the policy profile name, the reason codes and the three versions as separate columns, and its primary key is `(id, created_at)` because Postgres requires the partition key in it; for the same reason a foreign key to it names both columns (see the T-030 note). Every tenant table carries `client_id`, `decision_signal`, `human_review` and `exemplar` included. `lexicon_version` starts at 1, the empty data set, and an insert into it sends `NOTIFY screenwise_versions`. `model_version` is not created until Phase 3.

- Schema hardening (T-030): enum-like columns carry `CHECK (... IN (...))` constraints that mirror the Java enums (`EnumCheckConstraintTest` keeps them in step; `policy_profile.status` joined them in T-043), and scores and confidence stay in [0, 1]. `decision_signal` has a surrogate `id` and a foreign key `(decision_id, decision_created_at)` to `decision`; the extra timestamp is the price of a key to a partitioned table, and it is also what a later monthly partitioning of `decision_signal` would use. The review tables have no foreign key to `decision` yet: each would need `decision_created_at` too, and would stop a month being detached while its reviews remain, whose retention is not decided. `deep_review` is unique on `(client_id, decision_id)`, so concurrent deep-review calls store and queue once. `audit_log` rejects UPDATE, DELETE and TRUNCATE by trigger, whoever connects; an owner or superuser can still drop or bypass the trigger, so production runs the application as a role that is neither (runbook, Audit log). `lexicon_version` refuses a row whose `approved_by` equals its `created_by`, a backstop for the console's two-person rule. A test compares every migration with a committed checksum list, so a merged migration cannot be edited.
- Partitions: `decision` has one partition per UTC month and **no DEFAULT partition**. Rows in a default partition block creating the month they belong to until they are moved by hand, which turns a visible failure into a silent one; without it a missing month fails the writer's batch, counted as `screenwise.decisions.dropped{reason=write_failed}`. Start-up and a daily job create this month and next, so the job must fail for about a month before a write does (`screenwise.partitions.failures`). Detaching old months is a manual procedure in `docs/runbook/operations.md`.
- Retention (T-030): `decision.original_text_hashed_at` records when the retention job replaced the text with `hmac-sha256:<hex>`; see section 14 and the runbook. `exemplar.normalised_text` is outside the job until its rule is decided (inbox).
- Import (T-031): curated files reach the tables through the importer (`docs/runbook/import.md`), which writes only rows that differ and records one `lexicon_version` per import that changed something. `lexicon_entry.provenance` says who owns a row: `import:<file provenance>` for the importer, `console:<user>` for the console; the importer never overwrites a row it does not own. Any future console action that changes an imported row (retire, edit) must also rewrite its provenance, or the next import reverts it. Imported versions have `approved_by` null, like the seed's: the reviewed data PR is the approval (`docs/standards/security.md`).
- Policy profiles (T-043): `policy_profile.rules` is the JSON form in section 10; `status` is DRAFT, ACTIVE or RETIRED, and a partial unique index allows one ACTIVE version per name. A trigger refuses any UPDATE of `name`, `version` or `rules`, so a version recorded on a decision always means one set of rules, and a statement trigger sends `NOTIFY screenwise_versions` on every change. The migration seeds `default`, `strict` and `lenient` at version 1.
- Lexicon, restricted-name and policy changes publish a Postgres `NOTIFY`; each service instance reloads and swaps its in-memory structures atomically.
- `decision.original_text` is the field with privacy weight. Retention, and a hashing option after the retention period, are covered in section 14.
- Decisions are append-only. A later human review never rewrites the original verdict; it adds a row, and the current outcome is derived.
