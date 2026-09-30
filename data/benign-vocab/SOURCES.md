# Benign vocabulary and dataset sources (H-004)

Every external source the benign vocabulary or the evaluation data may draw on, with its licence. **Status: proposal for the owner's approval** (researched 2026-09-25 by Claude with Perplexity, and checked against the primary pages where one was reachable). The owner approves it by merging, or strikes rows out in review.

## The rule the owner set (2026-09-25)

1. A source whose licence **permits commercial use** (CC0, CC BY, MIT, BSD, Apache, LGPL used as data) is usable, with the attribution it asks for.
2. A source whose licence **forbids commercial use** (CC BY-NC, "research only", "no sale") is **excluded**.
3. A source that **states no licence** is treated as usable. This is the owner's risk decision: under copyright law, no licence means all rights reserved by default. Recheck such a source if the service is ever sold or offered outside the owner's own platform.

Recheck each licence at download time; terms change. Each vocabulary file records its source and licence in its header (`README.md`).

## Benign vocabulary

| Source | What it gives | Licence (where found) | Status | Notes |
| --- | --- | --- | --- | --- |
| **GeoNames**, ZA extract (`download.geonames.org/export/dump/ZA.zip`) | Place names: towns, suburbs, features | **CC BY 4.0** (the dump's `readme.txt`; geonames.org/export) | **Use** | Credit "GeoNames" with a link. Broad, but not authoritative. |
| **Wikidata** given-name and family-name items (query.wikidata.org) | First names and surnames | **CC0** (Wikidata licensing policy) | **Use** | No attribution needed. Worldwide and crowd-sourced; filter to names used in South Africa. Coverage of African names is patchy. |
| **SADiLaR NCHLT text corpora** (repo.sadilar.org), for deriving per-language word lists | Common words in each official language | **CC BY 2.5 South Africa**, confirmed on the item records for Afrikaans, isiZulu and isiXhosa | **Use** | Credit SADiLaR / NCHLT. Check each other language's record; if a record states nothing, the rule's point 3 applies. We derive frequency word lists ourselves. |
| **SADiLaR NCHLT lexicons** | Word lists and lexicons per language | Not found | **Use** (rule 3) | Recheck the item record at download. |
| **Leipzig Corpora Collection**, downloadable corpora (wortschatz.uni-leipzig.de/en/download) | Web and news text per language, for deriving word lists | **CC BY** for downloadable corpora (usage page) | **Use** | Credit the Leipzig Corpora Collection. Download the corpus and count words ourselves. |
| Leipzig query-service frequency data | Ready-made frequency lists from their web service | **CC BY-NC** (usage page) | **Excluded** | Non-commercial. Derive our own lists from the CC BY downloads instead. |
| **OpenStreetMap**, South Africa extract (download.geofabrik.de/africa/south-africa.html) | Place, street and landmark names | **ODbL 1.0** | **Use** | Credit "© OpenStreetMap contributors". Share-alike applies only if we publish the adapted database; an internal vocabulary is not published. |
| **Stats SA** census place names (main place / sub place, Census 2011) | Official census place names | Reuse allowed with acknowledgement; **the data may not be sold without permission** | **Use** (owner, 2026-09-25) | Acknowledge Stats SA as the source, and say the lists are our own processing. The owner confirmed no data will be sold. The list is never exported or offered to anyone. |
| **SA Geographical Names Council** / SAGNIS (sagns.gov.za) | Official geographical names | Not found; no bulk download found | **Use** (rule 3), if obtainable | Would need a request to the Department of Sport, Arts and Culture. GeoNames and OSM cover most of the same ground. |
| **Afrikaans Hunspell dictionary** (LibreOffice `af_ZA`) | Afrikaans word list | **LGPL**, plus public-domain parts (its README) | **Use** | Used as data. Keep the licence file with the derived list. |
| **Hunspell dictionaries for isiZulu, isiXhosa, Sesotho, Setswana, Sepedi** and others (Translate.org.za / LibreOffice) | Word lists | Not confirmed; usually GPL or LGPL, per each dictionary's licence file | **Use** (rule 1 if LGPL, rule 3 if unstated) | Read each dictionary's licence file at download. If one is GPL, using the words as data is generally fine, but confirm before copying files verbatim. |
| OpenTaal | Dutch word lists | n/a | **Not applicable** | No Afrikaans list exists. |
| VivA *Afrikaanse speltoetser* word list | Afrikaans word list | Not found; no download found | **Skip** | Covered by the Hunspell `af_ZA` list. |
| **ProfanityBench** literal-translation list (now `words-en-profanitybench.txt`) | 379 innocent English words, also useful as golden-set trap words | **MIT** (file header) | **Use** | Reviewed and approved by the owner on 2026-09-30 (H-004); phrases split into words. |
| Hand-curated group-name staples (stokvel, burial society, church, school and sports terms) | The words group names are built from | Owner's own | **Use** | Written by the owner or consultants, not by agents (`data/CLAUDE.md`). |
| `staples-groups.txt` (T-045) | Group-name staples in four languages, plus the innocent words the golden-set traps rely on | Owner's own | **In use, unreviewed** | LLM draft (Claude), 2026-09-26, under ADR 0006 as amended; the owner extends or replaces it. |
| `names-za.txt` (T-045) | Common South African first names and surnames | Owner's own | **Replaced** (T-044) | LLM draft (Claude), 2026-09-26, unreviewed; replaced in T-044. 98 of its 113 tokens are in the Wikidata name lists; the other 15 are all still listed by other imports, 13 of them also in the owner's `names-first-za.txt` and `names-surnames-za.txt`. |
| `places-za.txt` (T-045) | Well-known South African place names | Owner's own | **Replaced** (T-044) | LLM draft (Claude), 2026-09-26, unreviewed; replaced by the GeoNames and OpenStreetMap imports (T-044), which hold all its tokens. Stats SA was not imported (see below). |

## Evaluation and training data (golden set and Phase 3)

| Source | Languages | Licence (where found) | Status | Notes |
| --- | --- | --- | --- | --- |
| **AfriHate** (huggingface.co/datasets/afrihate/afrihate) | 15 African languages, including **isiZulu and isiXhosa**; about 90,000 tweets | **Apache 2.0** (the dataset card) | **Use** | The paper calls it a release "for the research community", but the stated licence permits commercial use. The text is tweets, so treat it as personal data (POPIA): evaluation only, never copied into logs. Does not cover Afrikaans, Sesotho, Setswana, Sepedi or South African English. |
| **HateXplain** (huggingface.co/datasets/Hate-speech-CNERG/hatexplain) | English; about 19,000 posts | **CC BY 4.0** in the card metadata, **MIT** in its README; both permit commercial use | **Use** | Credit the authors. US and global English, so a weak fit for South African usage. |
| **Jigsaw Toxic Comment Classification** (Kaggle) | English Wikipedia comments | Commonly listed as **CC0** (text) under Kaggle competition terms; not confirmed | **Use** (rule 3) | Recheck the competition's data terms when downloading. |
| **Jigsaw Unintended Bias / Civil Comments** | English; about 1.8 million comments | Not confirmed | **Use** (rule 3) | Recheck at download. |
| AfriSenti | African languages | Not confirmed | **Not applicable** | Sentiment, not hate speech. |

No independently documented South African hate-speech dataset (Afrikaans, Sesotho, Setswana, Sepedi, SA English) was found. Those languages depend on the human-curated lexicon (H-002) and golden set (H-005).

## Who does what

- **The owner** approves this table by merging the PR. The Stats SA row was approved on 2026-09-25. Every source and licence check in this file, including the 2026-09-30 additions, was approved by the owner on 2026-09-30 (H-004).
- **Agents** write the importers for approved rows (T-024 onwards): download, derive word lists, and write files with the source and licence in the header. They never scrape a source that is not approved here.

## Added 2026-09-30 (Claude; approved by the owner the same day)

| Source | What it gives | Licence (where found) | Status | Notes |
| --- | --- | --- | --- | --- |
| **lutangar/cities.json** (GitHub) | 975 South African populated places, GeoNames-derived | **CC BY 4.0** (repository README) | **Use** | Was tokenised into `places-za-cities.txt`, which T-044 replaced with the full GeoNames import; credit GeoNames and the repository. GeoNames itself was unreachable from the build environment. |
| **datasets/world-cities** (GitHub, Open Knowledge Foundation) | 304 South African cities with province names | **CC BY 4.0** data (README); code MIT | **Use** | Was merged into `places-za-cities.txt` (replaced in T-044); credit GeoNames. |
| **LibreOffice `af_ZA` Hunspell dictionary** (Translate.org.za) | 100,408 Afrikaans word forms after stripping affix flags (100,636 before T-044 left out the lexicon spellings) | **LGPL**, parts BSD and public domain (`README_af_ZA.txt`, kept as `LICENCE-af_ZA-hunspell.md`) | **Use** | `words-af-hunspell.txt`, regenerated by `scripts/vocab/import-hunspell.sh` from a pinned commit. A general dictionary lists vulgar words too; the importer leaves out every lexicon spelling, so the list produces no findings. Contains place and surname forms such as bafokeng and mofokeng. |
| `places-za-curated.txt`, `places-za-nature.txt`, `names-first-za.txt`, `names-surnames-za.txt`, `words-traps.txt`, `words-staples-groups-2.txt` | Knowledge-drafted lists: 1,080 place tokens incl. townships and suburbs, 238 nature names, 687 first names, 607 surnames, 286 Scunthorpe-type trap words, 680 group-name staples and function words | Owner's own | **In use, unreviewed** | LLM draft (Claude), 2026-09-30. Regenerate with the owner's generator in `scripts/vocab/local/` (kept out of git: it holds lexicon spellings). They stay beside the T-044 imports: each holds tokens no import has (for example 102 of the first names and 60 of the surnames are not in the Wikidata lists). A human reviews them. |

## Imported (T-044)

The importers in `scripts/vocab/` (see its README) turn the **Use** rows above into files, from inputs pinned in `scripts/vocab/pins.tsv` (URL, SHA-256, retrieval day). Licences as found at download on 2026-09-30:

| Source | Files | Licence found | Notes |
| --- | --- | --- | --- |
| GeoNames `ZA.zip` | `places-za-geonames.txt` | CC BY 4.0 (the dump's `readme.txt`) | Reachable directly this time. Replaces `places-za-cities.txt`. |
| OpenStreetMap, Geofabrik `south-africa-260101-free.shp.zip` | `places-za-osm.txt` | ODbL 1.0 | The 1 January 2026 extract, which Geofabrik keeps; its SHA-256 pin matches Geofabrik's MD5. |
| Wikidata names (`scripts/vocab/wikidata-names.rq`) | `names-first-za-wikidata.txt`, `names-surnames-za-wikidata.txt` | CC0 | Names borne by people with South African citizenship. |
| SADiLaR NCHLT text corpora, all eleven | `words-<lang>-nchlt.txt` | CC BY 2.5 ZA on every item record (Afrikaans, English, isiNdebele, isiXhosa, isiZulu, Sepedi, Sesotho, Setswana, Siswati, Tshivenda, Xitsonga) | Words counted by us from the CLEAN corpus. The pins match SADiLaR's MD5s. |
| Leipzig downloadable corpora | `../candidates/leipzig/words-{af,en,zu,xh,nso}-leipzig.txt` | CC BY (usage page) | **Candidates, not loaded** (owner, 2026-10-01, inbox option D): on the golden set they add no correct ALLOW and three false ones. Words counted by us from the sentences file. The download page is behind a bot check; the five corpora were found by their file names. |
| LibreOffice `af_ZA` Hunspell | `words-af-hunspell.txt`, `LICENCE-af_ZA-hunspell.md` | LGPL, parts BSD and public domain | Reproduces the owner's list from a pinned commit, less the lexicon spellings. |
| Translate.org.za Hunspell dictionaries (as Mozilla publishes them) | `words-{zu,xh,st,nso,tn,ss,ve,ts,nr}-hunspell.txt`, `LICENCE-<locale>-hunspell.md` | isiXhosa, Sesotho, Siswati, Xitsonga, isiNdebele: LGPL with CC BY 2.5 ZA (CTexT) and public-domain parts. Sepedi, Tshivenda: LGPL and public domain. **isiZulu: GPL-3.0-or-later** (README section 5; word lists public domain, used with permission or GPL). **Setswana: GPL-3.0-or-later** (Otlogetswe and Scannell) | LibreOffice ships no word list for these. Mozilla's add-on packages were the reachable copy (Translate.org.za's SourceForge files refuse scripted downloads). The isiZulu and Setswana lists are derived from GPL works and stay under GPL-3.0-or-later; their headers say so. The owner confirmed on 2026-10-01 that both may be used. The Setswana README carries the GPL-3.0 text; for isiZulu the text is kept as `LICENCE-zu_ZA-hunspell-gnu-gpl-3.md` (pinned from gnu.org). Each `LICENCE-<locale>-hunspell.md` is the package's README copied verbatim, as a licence notice must be; the Sesotho, Siswati and Tshivenda READMEs reuse passages written for the Northern Sotho dictionary, upstream. |
| Stats SA census place names | none | | Not imported: statssa.gov.za answers with a JavaScript bot check. Proposed as a follow-up with a human download. |
