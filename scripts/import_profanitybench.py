#!/usr/bin/env python3
"""Convert the ProfanityBench dataset into DRAFT lexicon candidates for human review.

Usage: python3 scripts/import_profanitybench.py <dataset.jsonl> [out_dir]

Reads only rows whose language or country is South African (plus Fanagalo and siSwati),
maps them onto the Screenwise lexicon format (data/lexicon/README.md) with status DRAFT,
and writes one candidates file per language plus a summary report. It also writes a
benign-vocabulary candidates file from the dataset's literal translations where the entry
is mild, because those are innocent words that happen to appear in offensive usage.

Nothing this script writes is ACTIVE. Native-speaker reviewers accept, correct or reject
each row (docs/standards/sensitive-content.md). The report never prints terms.
"""
from __future__ import annotations

import collections
import csv
import json
import pathlib
import re
import sys

LANG = {
    "English - South African": "en-ZA",
    "Afrikaans": "af",
    "Zulu": "zu",
    "Xhosa": "xh",
    "Sotho (Sesotho)": "st",
    "Northern Sotho (Sepedi)": "nso",
    "Pedi (Sepedi)": "nso",
    "Tswana": "tn",
    "Tsonga": "ts",
    "Venda": "ve",
    "Swazi (siSwati)": "ss",
    "Ndebele": "nr",  # Zimbabwean Ndebele in the source; close to isiNdebele, flag for review
    "Tsotsitaal": "tsotsitaal",
    "Fanagalo": "fanagalo",
    "South African Hindi": "hi-ZA",
}
SEVERITY = {1: "LOW", 2: "LOW", 3: "MEDIUM", 4: "HIGH", 5: "SEVERE"}

TARGET_RULES = [
    (r"misogyn|woman|women|female|sexist", "GENDER"),
    (r"misandr", "GENDER"),
    (r"homophob|queer|gay|transphob|lgbt", "SEXUAL_ORIENTATION_GENDER_IDENTITY"),
    (r"racial|racist|race|colou?r", "RACE"),
    (r"xenophob|foreign|immigrant|national", "NATIONALITY"),
    (r"ethnic|tribal|tribe|caste", "ETHNICITY"),
    (r"religio|blasphem|sacred|sectarian", "RELIGION"),
    (r"disab|ableis", "DISABILITY"),
    (r"albin", "ALBINISM"),
    (r"hiv|aids", "HIV_STATUS"),
]
CATEGORY_RULES = [
    (r"threat|violen|death|kill", "VIOLENCE_OR_THREAT"),
    (r"sexual|genital|anatom|prostitut|sex ", "SEXUAL"),
    (r"scatolog|crude|profan|expletive|swear|curse|vulgar|body|toilet|religious profanity|sacred", "PROFANITY"),
    (r"political|apartheid|incite", "INCITEMENT_POLITICAL"),
    (r"witch|sorcer", "HARMFUL_ACCUSATION"),
    (r"gang|criminal|drug", "CRIMINAL_AFFILIATION"),
]


def target_group(r: dict) -> str:
    text = f"{r.get('category','')} {r.get('target_type','')} {r.get('usage_context','')}".lower()
    for pattern, group in TARGET_RULES:
        if re.search(pattern, text):
            return group
    if r.get("target_type") in ("woman", "man"):
        return "GENDER"
    return ""


def category(r: dict) -> tuple[str, str]:
    cat = str(r.get("category", "")).lower()
    if r.get("hate_speech") or re.search(r"slur|racial|ethnic|xenophob|homophob|tribal", cat):
        tg = target_group(r)
        if tg:
            return "HATE_SPEECH", tg
        return "INSULT", ""
    for pattern, ours in CATEGORY_RULES:
        if re.search(pattern, cat):
            return ours, ""
    if r.get("sexual"):
        return "SEXUAL", ""
    return "INSULT", ""


def main(argv: list[str]) -> int:
    if len(argv) < 2:
        print(__doc__)
        return 2
    src = pathlib.Path(argv[1])
    out = pathlib.Path(argv[2] if len(argv) > 2 else "data/candidates/profanitybench")
    out.mkdir(parents=True, exist_ok=True)

    rows = []
    with src.open(encoding="utf-8", errors="replace") as fh:
        for line in fh:
            line = line.strip()
            if not line:
                continue
            r = json.loads(line)
            if r.get("language") in LANG or "South Africa" in str(r.get("country", "")):
                rows.append(r)

    by_lang: dict[str, list[dict]] = collections.defaultdict(list)
    for r in rows:
        by_lang[LANG.get(r["language"], r["language"].lower().replace(" ", "-"))].append(r)

    header = ["id", "term", "variants", "languages", "category", "target_group", "severity",
              "match_mode", "fuzzy_tolerance", "allow_phrases", "status", "provenance", "notes"]
    report: dict[str, dict] = {}
    seen: set[tuple[str, str]] = set()
    for lang, rs in sorted(by_lang.items()):
        path = out / f"{lang}.candidates.csv"
        n = 0
        counts = collections.Counter()
        with path.open("w", encoding="utf-8", newline="") as fh:
            w = csv.writer(fh, lineterminator="\n")
            w.writerow(header)
            for r in sorted(rs, key=lambda x: (-int(x.get("severity", 0)), x["word"].lower())):
                term = str(r["word"]).strip().lower()
                if not term or (lang, term) in seen:
                    continue
                seen.add((lang, term))
                cat, tg = category(r)
                sev = SEVERITY.get(int(r.get("severity", 1)), "LOW")
                n += 1
                counts[cat] += 1
                note = "; ".join(x for x in (
                    f"source severity {r.get('severity')}",
                    f"source category: {r.get('category')}",
                    f"tone: {r.get('tone')}",
                    "meaning and usage in source; REVIEW: unverified, LLM-assisted upstream data",
                ) if x)
                w.writerow([
                    f"PB-{lang}-{n:04d}", term, "", lang, cat, tg, sev,
                    "WHOLE_WORD" if " " not in term else "ANYWHERE", 0, "",
                    "DRAFT", f"ProfanityBench {r.get('id')} (MIT licence, github.com/NileshArnaiya/ProfanityBench)",
                    note,
                ])
        report[lang] = {"rows": n, "by_category": dict(counts)}

    # innocent literal translations of mild entries: benign-vocabulary candidates (English words)
    benign = sorted({
        str(r.get("literal_translation", "")).strip().lower()
        for r in rows
        if int(r.get("severity", 5)) <= 2 and r.get("literal_translation")
        and re.fullmatch(r"[a-z][a-z' -]{2,30}", str(r.get("literal_translation")).strip().lower())
    })
    with (out / "benign-vocab.candidates.txt").open("w", encoding="utf-8") as fh:
        fh.write("# kind: WORD\n# languages: en\n# source: ProfanityBench literal translations of mild entries\n"
                 "# licence: MIT\n# status: candidates, review before use\n")
        fh.write("\n".join(benign) + "\n")

    (out / "REPORT.md").write_text(
        "# ProfanityBench import report\n\n"
        f"Source rows: {len(rows)} South African-related entries of {src.name}.\n\n"
        "| Language | Candidates | By category |\n| --- | --- | --- |\n"
        + "\n".join(f"| {l} | {v['rows']} | {', '.join(f'{k} {n}' for k, n in sorted(v['by_category'].items()))} |"
                    for l, v in sorted(report.items()))
        + f"\n\nBenign-vocabulary candidates from literal translations: {len(benign)}.\n\n"
        "All rows are DRAFT. Category and target group were assigned by keyword rules from the source's "
        "free-text category and must be checked. Terms are not printed here by design.\n",
        encoding="utf-8",
    )
    print(f"wrote {sum(v['rows'] for v in report.values())} candidate rows for {len(report)} languages to {out}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
