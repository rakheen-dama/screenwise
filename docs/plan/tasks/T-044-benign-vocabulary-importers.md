---
id: T-044
title: "Benign vocabulary importers for the approved sources"
phase: 1
status: done
owner: agent
model: opus
depends_on: [T-024, H-004]
human_gate: false
design_refs: [docs/design/04-tier1-pipeline.md, data/benign-vocab/SOURCES.md, data/benign-vocab/README.md]
---

## Goal

Turn the sources the owner approved in `data/benign-vocab/SOURCES.md` into benign-vocabulary files under `data/benign-vocab/`. Coverage is "likely the single biggest lever on the 90% target" (design 5.4), and no other task produces the vocabulary itself. Found in the T-015 ordering review.

## Scope

- One repeatable import script per approved source, under `scripts/vocab/`. Each script downloads the pinned file, derives tokens, and writes `data/benign-vocab/<kind>-<source>.txt` with the header `README.md` requires (source, licence with link, kind, languages).
- Sources, in order of value:
  1. place names: GeoNames ZA, the OpenStreetMap South Africa extract, and Stats SA census place names (acknowledged, never exported);
  2. first names and surnames from Wikidata (CC0), filtered to names used in South Africa;
  3. per-language common words derived from the SADiLaR NCHLT corpora and the Leipzig downloadable corpora (frequency-ranked, with a cut-off documented per language);
  4. the Afrikaans Hunspell list and the other South African Hunspell dictionaries, where their licence files allow.
- Rows marked Excluded in `SOURCES.md` are never used, and no source outside the table is scraped (sensitive-content standard).
- Record the exact file version, download URL and date for each source, so a rerun is reproducible.
- Tokens are lower-cased with `Locale.ROOT` and deduplicated. Tokens that are also lexicon terms are reported by the T-024 cross-dataset rule and left out.
- Report coverage before and after on the synthetic golden set, and on H-005's golden set once it exists.

**Leipzig dropped (owner, 2026-10-01).** The Leipzig downloadable corpora in item 3 were imported, measured and then dropped from the project at the owner's decision: on the golden set they added no correct ALLOW and 3 false ones. `SOURCES.md` marks them Excluded; common words come from NCHLT alone.

**Owner's lists (2026-09-30, PR #66).** `data/benign-vocab/` already holds `places-za-cities`, `places-za-curated`, `places-za-nature`, `names-first-za`, `names-surnames-za`, `words-af-hunspell`, `words-staples-groups-2`, `words-traps` and `words-en-profanitybench`, built by the owner's own generator (kept outside the repo because it holds lexicon spellings). An importer for a source those files already cover either reproduces the file from its pinned input or replaces it, and the PR says which. Sources approved in H-004 (inbox, 2026-09-30).

## Out of scope

- Group-name staples such as stokvel and burial society: the owner or consultants write those (`data/CLAUDE.md`).
- Loading and matching: T-024 (the index) and T-031 (the importer into the database).

## Acceptance criteria

- [x] Every generated file validates in `./scripts/verify.sh` (`DataDirectoryValidationTest`) and names its source and licence in its header.
- [x] Each script is rerunnable and produces byte-identical output from the same pinned input (a test over a small checked-in sample).
- [x] A unit test shows a lexicon-term collision is reported by entry id and left out, never printed.
- [x] Coverage on the golden set is reported in the PR, before and after.
- [x] `./scripts/verify.sh` passes.

**Evidence.**
1. `DataDirectoryValidationTest` passes over the 25 imported vocabulary files, and the loader refuses a file whose `source` or `licence` is missing. `VocabularyFile` refuses blank header values, and `VocabularyFileTest.theRenderingLoadsWithoutProblems` loads a rendering. Imported files add no cross-dataset findings: 326 on `main`, 92 now, all in the owner's hand-made lists.
2. `GeoNamesSourceTest`, `OsmSourceTest`, `WikidataNamesSourceTest`, `NchltSourceTest` and `HunspellSourceTest` each import a checked-in sample twice and compare both runs with a checked-in expected file. On the real inputs, `run.sh all` twice gave identical SHA-256 sums for every file.
3. `LexiconCollisionsTest.leavesOutALexiconTermAndReportsItsEntryIdNeverTheToken` and `VocabularyImportTest.aLexiconCollisionIsLeftOutAndLoggedByEntryIdNeverByToken`. Variants, universal entries and mark-free spellings are in `leavesOutVariantsUniversalTermsAndSpellingsThatDifferOnlyByMarks`.
4. `scripts/vocab/coverage.sh` before and after, in the PR and in `PROGRESS.md`. With the owner's option D (2026-10-01): known tokens 46.9% to 73.2%, items fully known 95 to 232, verdicts ALLOW/BLOCK/REVIEW 100/448/187 to 170/447/118.
5. `./scripts/verify.sh` passed locally (2m17s), and again after round 1 of review.

## Plan

**Where the code lives.** The importers are Java in core's test tree (`za.co.screenwise.core.vocabimport`), run through a `vocab` Maven profile the way `perf` runs `PerfGate`. Java, not Python, because the two rules that matter are already Java: what a token is (`Words`, the primary normaliser) and when a token is a lexicon spelling (`DataSetValidator.findings()`, the T-024 cross-dataset rule). Reusing them means an imported file cannot disagree with validation, and the tests run in `verify` with the rest (ADR 0007: two layers only). Test tree, not core main: the importers download and write files, and core main does no I/O.

**Scripts.** `scripts/vocab/import-<source>.sh` per source, each a one-line call of `scripts/vocab/run.sh <source> [--refresh]`, which runs `./mvnw -Pvocab -pl screenwise-core process-test-classes`. Pins (id, URL, SHA-256, retrieval date) live in `scripts/vocab/pins.tsv`; downloads go to a cache outside the repo and are refused when the hash differs, unless `--refresh` re-pins them. `scripts/vocab/coverage.sh` prints golden-set coverage (aggregates only).

**Types (test tree).**
- `TokenExtractor`: raw text to vocabulary tokens: the engine's token spans of the primary form, taken from the original text, lower-cased with `Locale.ROOT`, NFC, joiners in ASCII form; tokens with digits, emoji or anything but word code points and joiners are dropped; each must pass `Words.isSingleToken` as the loader checks it.
- `VocabularyFile` (header plus sorted, deduplicated tokens) and its rendering; header keys as `data/benign-vocab/README.md` asks, plus `# url:`, `# sha256:`, `# retrieved:`, `# cut-off:` comments.
- `LexiconCollisions`: runs `DataSetValidator` over `data/lexicon/*.csv` and the rendered file, leaves out every token its findings name, and reports entry ids and rules only.
- `Pin`, `Pins`, `Fetcher` (download, hash, cache).
- One `VocabularySource` per source: `GeoNamesSource` (ZA dump, `name` and `asciiname`), `OsmSource` (Geofabrik yearly shapefile extract, name fields of the place, POI, road, water and nature layers, read from the DBF files), `WikidataNamesSource` (given and family names of South African citizens, `P1705` native label), `NchltSource` (CLEAN corpus per language, counted by us), `HunspellSource` (LibreOffice `af_ZA` at a pinned commit, Translate.org.za dictionaries from their Mozilla add-on packages; flags stripped, `SET` encoding honoured, licence README kept beside the list).
- `VocabImport` (main) and `GoldenSetCoverage` (main, aggregates only).

**Tests.** Per source, a small checked-in sample in the source's own format (archives built in the test from text samples): the output equals a checked-in expected file byte for byte, and a second run gives the same bytes. The expected files pass `BenignVocabularyLoader`. A collision test with the synthetic lexicon (`zzbadword`, `LEX-zz-0001`): the token is left out, the report names the entry id and rule, and neither report nor output contains the token. Unit tests for token extraction (joiners, digits, emoji, marks, case), pins parsing, the hash check, the zip and DBF readers and their size limits, and the Hunspell encoding. (A tar.gz reader was built for Leipzig and removed with it.)

**Not importable from here.** Stats SA census place names: statssa.gov.za answers with a JavaScript bot check, which an importer should not get round; proposed as a follow-up with a human download. SAGNC has no bulk download (already "if obtainable").

**Risks.** Big word lists make more words "known", including crude words the lexicon does not yet list; the lexicon still wins on every listed spelling, and the frequency cut-offs keep corpus noise out. GPL word lists (some Translate.org.za dictionaries) are used as data, as `SOURCES.md` allows, and flagged in the PR. Vocabulary growth could drop fuzzy hits the golden set relies on; `CuratedGoldenSetTest` and its baseline catch that, and the PR reports before and after.

## Follow-ups

- **Activate which lists:** answered by the owner on 2026-10-01: D, and Leipzig dropped from the project. Its importer, lists and pins are gone, and `SOURCES.md` marks it Excluded. Expected-BLOCK items answered ALLOW go from 17 to 42 (45 with Leipzig).
- **Lexicon gaps behind the new false allows** (H-002 curators): the items are listed by id in the inbox item (25 under D). A phrase or term closes each.
- **Stats SA census place names** (proposed task): a human downloads the Census 2011 main-place and sub-place names (statssa.gov.za has a bot check), then an importer reads that file, pinned like the others.
- **Wikidata names without a native label** (proposed task): items without P1705 are missed. A fallback on `mul` and `en` labels timed out as one query, so split it by kind or by batches of items.
- **Hunspell affix expansion** (proposed task, needs a dependency decision): the lists hold stems. Expanding affixes would add the prefixed forms of the Bantu languages, which need an affix engine.
- **App import of the full vocabulary** (proposed task): T-031's importer has not been timed with 641,484 tokens (`docker-compose.data.yml`). Check the import time and the snapshot build on prof-test with the real data.
- **Owner's drafted name and place lists**: `names-first-za.txt` (102 tokens) and `names-surnames-za.txt` (60) hold names that Wikidata lacks. They stay until a human reviews them.
