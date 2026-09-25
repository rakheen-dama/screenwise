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

- Skeleton schema (T-011, migrations under `screenwise-app/src/main/resources/db/migration`): list-valued columns (variants, languages, aliases, qualifiers, exceptions) are `text[]`; allow-phrases stay in `lexicon_exception`. `benign_vocab` also stores each source's `licence`. `decision` stores the policy profile name, the reason codes and the three versions as separate columns, and its primary key is `(id, created_at)` because Postgres requires the partition key in it; for the same reason `decision_signal` and the review tables carry `decision_id` without a foreign key until T-030. Every tenant table carries `client_id`, `decision_signal`, `human_review` and `exemplar` included. `lexicon_version` starts at 1, the empty data set, and an insert into it sends `NOTIFY screenwise_versions`. `model_version` is not created until Phase 3.

- Lexicon, restricted-name and policy changes publish a Postgres `NOTIFY`; each service instance reloads and swaps its in-memory structures atomically.
- `decision.original_text` is the field with privacy weight. Retention, and a hashing option after the retention period, are covered in section 14.
- Decisions are append-only. A later human review never rewrites the original verdict; it adds a row, and the current outcome is derived.
