---
id: T-020
title: Normalisation pipeline with multiple candidates
phase: 1
status: done
owner: agent
model: fable
depends_on: [T-015]
human_gate: false
design_refs: [docs/design/04-tier1-pipeline.md, docs/adr/0008-walking-skeleton-first.md]
---

## Goal

Turn raw input into a small, bounded set of normalised candidates that defeat common evasion, while keeping a map back to the original text.

## Scope

**Delivered by the skeleton (T-010):** the `Normaliser` interface (first candidate is primary), `NormalisedText` (code points plus a per-combining-sequence offset map to the original), `DefaultNormaliser` with NFKC, `Locale.ROOT` lower case and fixed digit folding (`0 3 4 5 7`, never `1`) emitted as a second candidate when it changes anything, and `Words` (word boundaries; T-024 owns it). Terms, names and vocabulary are indexed through the same normaliser's primary candidate (`SnapshotBuilder`); keep that contract, so the primary candidate stays the cache key (T-034) and the stored `normalised_text` (T-011).

**Remaining, from section 5.1:**

- Confusable folding. `screenwise-core/CLAUDE.md` expects ICU4J, but core has no runtime dependency today and any new one needs an ADR. Write the ADR (next free number, status proposed) weighing ICU4J (`SpoofChecker` skeletons, a large jar, start-up cost) against a JDK-only table covering the confusables that matter for short names (Cyrillic and Greek look-alikes, fullwidth forms already handled by NFKC). Name the trade-off; the human accepts.
- Zero-width and format character removal (`Cf`: zero-width space and joiner, bidi marks). The API rejects control characters but lets `Cf` through, so a zero-width character inside a term evades the skeleton matcher (from T-012 follow-up 8).
- Diacritic stripping as an extra candidate (Tshivenda, Sepedi and Afrikaans marks used or dropped inconsistently).
- Leetspeak and symbol substitution with ambiguous mappings producing several candidates (`1` is `i` or `l`; `@`, `$`, `|`), replacing the fixed folding.
- Number-only words: decide whether digit folding touches a word with no letters (today `2024` becomes a letter string; harmless under whole-word matching, wrong once modes widen). Recommend leaving all-digit words alone; record the rule in `04-tier1-pipeline.md` (from T-010 follow-up 4).
- Repeated-character collapse, separator removal as an extra candidate, emoji to token.
- Hard cap on candidates, set on `SnapshotBuilder` (default 16), with a deterministic priority order; the primary candidate is always first and never changes for a given input across versions of the same steps.
- Offset map exact for every step, including the ones that expand or contract text (T-010 risk note: NFKC was exact only per combining sequence).
- Steps composable, individually tested, allocation-conscious (no regex, no streams, no boxing inside per-character loops).

## Out of scope

- The tokeniser and `Words` (T-024), match modes (T-021), running the restricted-name matcher and coverage on every candidate (T-023, T-026).
- Changing the API's validation: `ScreeningService` keeps rejecting control characters; `Cf` characters are normalised away, not rejected.

## Acceptance criteria

- [x] Table-driven tests for each step, with synthetic words carrying Tshivenda, Sepedi and Afrikaans diacritics, mixed scripts, emoji sequences, surrogate pairs, and a fixture term with a zero-width space and a zero-width joiner inside it (from T-012 follow-up 8).
- [x] Properties over generated Unicode input, in plain JUnit: no exception, each candidate is idempotent under the pipeline, candidate count within the cap, offset map valid (in bounds, monotone, every output code point maps to an original span).
- [x] Ambiguous leet (`1`) yields both readings; `zzb4dw0rd`, `z z b a d w o r d`, `zzbaaadword`, `zz-bad-word` and `zzbadword` with a zero-width space inside all produce a candidate equal to `zzbadword`; the primary candidate of `zzbadword` is unchanged.
- [x] The number-only word rule is recorded in `docs/design/04-tier1-pipeline.md` and tested.
- [x] An ADR is proposed for the confusable-folding dependency decision (ICU4J or JDK-only), and `screenwise-core/CLAUDE.md` says what was chosen.
- [x] `e2e/tests/api/screen.spec.ts` gains a case: the obfuscated HIGH term with a zero-width space inside it is BLOCK through `/v1/screen` (the skeleton lets it through).
- [x] A timing test shows 100 code points normalise in well under 1 ms after warm-up; numbers in the PR (the JMH benchmark is T-038's). Measured on a laptop: 27 µs with every step engaged at the cap, 1 µs for a plain name, about 300 µs for 100 compatibility ligatures (1,800 code points after NFKD; about 2.4 ms on the CI runner, bounded in the test relative to the ordinary input).
- [x] Every `SKELETON` marker naming T-020 is removed; `./scripts/verify.sh` passes (7,218 core and 252 app tests).

## Plan

Revised after the architect's challenge (three blockers taken: separator narrowing, step order, folding on decomposed bases).

**Shape.** `DefaultNormaliser` stays the only `Normaliser` and orchestrates package-private step classes in `normalise`, each a static function over `NormalisedText` that returns the same instance when it changes nothing, so "changed" is an identity check and unchanged text allocates nothing. `Growable` becomes `TextBuilder`. A bounded `Candidates` accumulator keeps insertion order, canonicalises and de-duplicates every derived candidate before counting it, and stops at the cap. `NormalisedText` gains a step bitmask (`isPrimary()`, `derivedBy(Step)`) so T-021 and T-026 can weigh a hit by the candidate it came from without touching every step later.

**Primary candidate** (canonical, `CaseFold`, applied to raw input and to every derived candidate):

1. `Presentation.isRemovable`: dropped before NFKD so a mark separated from its base by a removed character still composes. `Cf` (zero-width space and joiner, bidi marks, soft hyphen, tags), the other default-ignorable code points (combining grapheme joiner, Hangul fillers, Khmer and Mongolian selectors, `FFF0–FFF8`, all of `E0000–E0FFF`), variation selectors (`FE00–FE0F`, `E0100–E01EF`, both `Mn`), emoji skin-tone modifiers (`1F3FB–1F3FF`, `Sk`) and the keycap enclosing mark `20E3` (`Me`). An emoji sequence reduces to its base code points. T-020 delivers only this stripping; `Words` still treats emoji as boundaries until T-024.
2. Per combining sequence: NFKD, then `Confusables.fold` on every code point (so the base of a composed Cyrillic `ё` or Greek `ά` is seen), then `Locale.ROOT` lower case, then NFC. NFKD followed by NFC is NFKC, so this is still two `Normalizer` calls. Single ASCII code points take today's fast path.
3. `Confusables`: ICU4J's `SpoofChecker` skeleton asked one non-ASCII letter at a time, accepted only when the answer is ASCII letters alone, memoised per code point; plus the negative-squared letters `1F170–1F189` by arithmetic. ASCII never reaches the skeleton. Regional indicators are left alone: folding a flag to letters would turn a benign emoji into an unknown word and lower coverage. ADR 0009, proposed. (The first draft generated a JDK-only table with a script; the owner relaxed the dependency rule on 2026-09-26 and the table and script were removed.)

**Extra candidates**, applied cumulatively to every candidate so far, in this order, until the cap:

- `Diacritics.strip`: per non-ASCII code point, NFD, drop `Mn`, NFC, only when the base is Latin (below `U+0250` or in `1E00–1EFF`); `ø đ æ` do not strip.
- `Separators`: up to two candidates. (a) Whitespace-preserving: a punctuation or symbol code point between two word code points is deleted (`zz-bad-word society` → `zzbadword society`), and a run of two or more consecutive whitespace-separated words of at most two code points is joined (`z z b a d w o r d society` → `zzbadword society`). Leet-table symbols count as word code points here so `z z b @ d` → `zzb@d`. (b) Flat: every non-word code point removed, whitespace included, emitted last so the cap drops it first; it catches `zz brand` when the term is the whole input. Whole-word matching still applies at candidate ends; a term spanning an original word boundary in the flat candidate is a recorded risk.
- `Repeats.collapse`: a run of three or more identical letters becomes one (`zz` survives; digits are skipped so `2000` stays).
- `Leet.readings`: table `0→o 1→i|l 3→e 4→a 5→s 7→t 8→b 9→g @→a $→s |→i|l +→t`. Runs last so joined words are folded (`z z b 4 d w 0 r d` → `zzb4dw0rd` → `zzbadword`). The digit-only rule: a word made of digits alone is never folded, so `2024`, `007` and `3 5 7` stay. Readings are per word, at most four per candidate: all first readings, all second readings, then the first and the second ambiguous position of each word flipped; so a term keeps both readings of its `1` whatever stands before it.

**Cap.** `DefaultNormaliser(int maxCandidates)`, default 16, `SnapshotBuilder.maxCandidates(int)`; the primary is always first and does not depend on the cap. Right after the primary come the two forms with every step applied (through the joined and through the flat separator candidate) and their leet readings, so the cap can never drop the form an evader stacked every trick into; the cumulative expansion follows. Worst case before the cap is 2 × 3 × 2 × 4 = 48; a typical multi-word ASCII name yields 2.

**Offsets.** Removal drops entries; expansion repeats the span; contraction (composition, repeat collapse, joining) spans first start to last end. The property test checks bounds, monotone starts and ends, and a non-empty span for every output code point.

**Tests.** One table-driven test class per step; `DefaultNormaliserTest` for composition, the acceptance strings (plus `z z b a d w o r d society` and `zz-bad-word society`, every fixture obfuscation list), the cap and ordering; `NormalisationPropertiesTest` over a seeded generator (interesting pools plus random scalar values, lengths 0–100, about 3,000 inputs): no exception, count within the cap, no duplicates, offsets valid, every candidate is its own primary. Timing test publishes the average through JUnit's `TestReporter`. e2e: the zero-width case in `screen.spec.ts` (committed ahead), run with `./scripts/e2e.sh`.

**Docs.** ADR 0009 (ICU4J skeletons per code point, proposed; the first draft was a JDK-only table and flipped when the owner relaxed the dependency rule on 2026-09-26); section 5.1 gains the step order, the digit-only rule and the cap; `docs/design/14-stack-deployment.md` names ICU4J for skeletons and the default-ignorable property; both `CLAUDE.md` files say libraries are welcome in core and name the allowlist rule; `Normaliser` Javadoc states what the primary contains.

**Inbox.** Two questions, non-blocking: should `Versions` carry a normaliser version (this task changes the stored `normalised_text` for mixed-script and zero-width input); should text that is empty after normalisation (a lone zero-width space) be a 400 (T-033).

## Follow-ups

Proposed tasks, none started here:

1. **Coverage gap for unfolded homoglyphs (policy).** A Latin word with one letter whose look-alike is not an ASCII letter (Cyrillic `в`, lowercase Cherokee) is unknown to the vocabulary but the default profile allows anything at 60% coverage, so such a word inside a benign three-word name is ALLOW. With ICU folding (ADR 0009) the gap is small; closing it is a policy rule that a word mixing scripts is never counted as known (T-025 or T-026), or a small post-map from small capitals to ASCII. Raised by the security review; noted in ADR 0009.
2. **Weigh hits by candidate provenance (T-021, T-026).** `NormalisedText.derivedBy(Step)` is in place. The flat separator candidate joins every word, so a term can match there only when it equals the whole joined input; the joined candidate fuses runs of short words (`a b stokvel` becomes `ab stokvel`). T-021 should decide the score of a hit found only in a derived candidate, and whether whole-word checks should also consult original boundaries through the offset map.
3. **Bidi controls in the review queue (console).** `normalised_text` is now free of format characters, but `queue.html` renders `original_text`, where a right-to-left override still changes how a reviewer reads the name. Wrap the text in `<bdi>` or show format characters as visible markers. Existing gap, found by the security review.
4. **Emoji as tokens (T-024).** This task reduces an emoji sequence to its base code points; making each one a token of the tokeniser, and deciding how emoji count for coverage, is T-024's (its scope sentence now says so).
5. **Separator symbols that are also leet symbols.** `@ $ | +` count as word code points, so `zz+bad+word` never reaches `zzbadword`. A third separator candidate that deletes them is cheap if the golden set shows the pattern. Recorded in section 5.1 as a known gap.
6. **A tripled ambiguous digit never gets its collapsed reading.** Repeats never collapse digits and leet runs last, so `wor111d` yields `woriiid` and `worlll d`-style readings but never `world`. Adding `Repeats.collapse` of each leet reading to the fully derived chain closes it at the cost of two slots; worth doing if the golden set shows the pattern. Found by the security review, round three.
7. **Blank letters that survive in the primary.** U+2800 BRAILLE PATTERN BLANK, U+16FE4 KHITAN SMALL SCRIPT FILLER, U+1D159 MUSICAL SYMBOL NULL NOTEHEAD, U+1680, U+2028 and the C1 controls U+0080–U+009F are neither default-ignorable nor format characters, so they stay in the stored and cached primary (the separator candidates still recover the word). Add them to `Presentation`, or have the API reject C1 controls with the C0 ones (T-033). Found by the security review.
8. **Warm the normaliser before readiness.** The first skeleton call loads ICU's data (about 40 ms) and the first `normalise` a few milliseconds more; the app does not call the engine at start-up yet. When T-034 or the deployment task wires readiness, normalise a fixture string first so no request pays it.
9. **Benchmark the post-NFKD expansion (T-038).** A 100 code point request of compatibility ligatures is 1,800 code points after NFKD and is the real per-request cost ceiling (about 300 µs on a laptop, 2.4 ms on the CI runner). Add it as a JMH case so the number is tracked under load. From the security review.
10. **Reject text that is empty after normalisation (T-033)** and **a normaliser version in `Versions`**: both in `HUMAN-INBOX.md`.
