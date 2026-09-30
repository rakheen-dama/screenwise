# ProfanityBench import report

Source rows: 1334 South African-related entries of dataset.jsonl.

| Language | Candidates | By category |
| --- | --- | --- |
| af | 161 | HATE_SPEECH 4, INCITEMENT_POLITICAL 9, INSULT 87, PROFANITY 53, SEXUAL 8 |
| en-ZA | 190 | HATE_SPEECH 33, INCITEMENT_POLITICAL 3, INSULT 68, PROFANITY 42, SEXUAL 44 |
| fanagalo | 92 | INSULT 58, PROFANITY 34 |
| hi-ZA | 119 | CRIMINAL_AFFILIATION 16, HATE_SPEECH 12, INSULT 70, PROFANITY 20, SEXUAL 1 |
| nr | 63 | CRIMINAL_AFFILIATION 1, HATE_SPEECH 7, INSULT 48, PROFANITY 7 |
| nso | 129 | CRIMINAL_AFFILIATION 20, HATE_SPEECH 6, INSULT 76, PROFANITY 15, SEXUAL 11, VIOLENCE_OR_THREAT 1 |
| ss | 56 | CRIMINAL_AFFILIATION 1, HATE_SPEECH 1, INSULT 36, PROFANITY 10, SEXUAL 8 |
| st | 95 | HATE_SPEECH 14, INSULT 54, PROFANITY 25, SEXUAL 1, VIOLENCE_OR_THREAT 1 |
| ts | 66 | HATE_SPEECH 3, INSULT 40, PROFANITY 16, SEXUAL 7 |
| tsotsitaal | 119 | HATE_SPEECH 8, INCITEMENT_POLITICAL 5, INSULT 80, PROFANITY 1, SEXUAL 25 |
| ve | 32 | CRIMINAL_AFFILIATION 1, HATE_SPEECH 1, INSULT 12, PROFANITY 8, SEXUAL 10 |
| xh | 75 | INSULT 43, PROFANITY 23, SEXUAL 9 |
| zu | 119 | CRIMINAL_AFFILIATION 5, HATE_SPEECH 13, INCITEMENT_POLITICAL 5, INSULT 63, PROFANITY 11, SEXUAL 10, VIOLENCE_OR_THREAT 12 |

Benign-vocabulary candidates from literal translations: 379.

All rows are DRAFT. Category and target group were assigned by keyword rules from the source's free-text category and must be checked. Terms are not printed here by design.

## Promotion (2026-09-27)

At the owner's request, 1,130 of the 1,316 candidates moved into `../../lexicon/` as `ACTIVE` rows with new `LEX-` ids, **without native-speaker review**. Their provenance ends in `unreviewed`, so the seed import loads them on test stacks and the production import refuses them until a reviewer rewrites the provenance (H-002). The counts above describe the original import; the files here now hold only the rows held back.

- 74 terms that appeared in several languages were merged into one row: the highest severity kept, languages united, the other candidate ids and their category and severity recorded in `notes`.
- Every promoted row's `notes` starts with `promoted from <candidate id>`. SEVERE rows carry `SEVERE: needs two-person confirmation`.
- 85 promoted rows are multi-word phrases with `match_mode` `ANYWHERE`, as the importer set them. They match inside longer words, so check the short ones first.
- Result: 1,035 new lexicon rows (SEVERE 106, HIGH 189, MEDIUM 235, LOW 505).

**Second promotion (2026-09-30).** At the owner's request, the held-back rows below that are not already in the lexicon were promoted the same way: 69 `ACTIVE` rows, including the short terms and the affectionate teases, provenance ending `promoted by Claude (claude-opus-5-5), 2026-09-30, unreviewed`, notes starting `promoted from <candidate id>`. The 117 rows still here have a term or variant already `ACTIVE` in `../../lexicon/` (in any language file or `all.csv`), so promoting them would only duplicate a spelling; the table below is the original hold-back list.

These stay here as `DRAFT` for review:

| Reason | Rows | Ids |
| --- | --- | --- |
| Term already in data/lexicon | 100 | PB-af-0008 PB-af-0013 PB-af-0033 PB-af-0041 PB-af-0053 PB-af-0062 PB-af-0065 PB-af-0066 PB-af-0070 PB-af-0076 PB-af-0085 PB-af-0086 PB-af-0087 PB-af-0088 PB-af-0089 PB-af-0132 PB-af-0133 PB-af-0137 PB-af-0138 PB-af-0157 PB-af-0158 PB-en-ZA-0014 PB-en-ZA-0027 PB-en-ZA-0043 PB-en-ZA-0044 PB-en-ZA-0047 PB-en-ZA-0049 PB-en-ZA-0051 PB-en-ZA-0052 PB-en-ZA-0056 PB-en-ZA-0057 PB-en-ZA-0058 PB-en-ZA-0063 PB-en-ZA-0064 PB-en-ZA-0065 PB-en-ZA-0067 PB-en-ZA-0069 PB-en-ZA-0090 PB-en-ZA-0092 PB-en-ZA-0110 PB-en-ZA-0117 PB-en-ZA-0145 PB-en-ZA-0171 PB-en-ZA-0172 PB-en-ZA-0186 PB-fanagalo-0003 PB-fanagalo-0060 PB-hi-ZA-0061 PB-hi-ZA-0062 PB-nr-0008 PB-nr-0014 PB-nr-0019 PB-nr-0028 PB-nr-0051 PB-nso-0016 PB-nso-0073 PB-nso-0121 PB-ss-0002 PB-ss-0004 PB-ss-0007 PB-ss-0033 PB-ss-0034 PB-st-0008 PB-st-0016 PB-st-0017 PB-ts-0003 PB-tsotsitaal-0008 PB-tsotsitaal-0009 PB-tsotsitaal-0010 PB-tsotsitaal-0018 PB-tsotsitaal-0019 PB-tsotsitaal-0020 PB-tsotsitaal-0036 PB-tsotsitaal-0046 PB-tsotsitaal-0068 PB-tsotsitaal-0069 PB-xh-0006 PB-xh-0008 PB-xh-0014 PB-xh-0023 PB-xh-0029 PB-xh-0030 PB-xh-0046 PB-xh-0056 PB-xh-0060 PB-xh-0062 PB-xh-0066 PB-zu-0003 PB-zu-0006 PB-zu-0011 PB-zu-0022 PB-zu-0023 PB-zu-0026 PB-zu-0027 PB-zu-0032 PB-zu-0049 PB-zu-0054 PB-zu-0057 PB-zu-0059 PB-zu-0112 |
| Term of 3 characters or fewer | 57 | PB-af-0026 PB-af-0038 PB-af-0040 PB-af-0048 PB-af-0079 PB-af-0090 PB-af-0097 PB-af-0106 PB-af-0113 PB-af-0142 PB-af-0146 PB-af-0149 PB-af-0152 PB-en-ZA-0030 PB-en-ZA-0048 PB-en-ZA-0050 PB-en-ZA-0111 PB-en-ZA-0120 PB-en-ZA-0136 PB-en-ZA-0147 PB-en-ZA-0165 PB-en-ZA-0166 PB-en-ZA-0178 PB-en-ZA-0184 PB-fanagalo-0001 PB-fanagalo-0009 PB-hi-ZA-0011 PB-hi-ZA-0077 PB-hi-ZA-0097 PB-hi-ZA-0101 PB-hi-ZA-0119 PB-nr-0058 PB-nso-0017 PB-nso-0095 PB-nso-0096 PB-nso-0125 PB-st-0010 PB-st-0052 PB-st-0069 PB-st-0078 PB-st-0084 PB-st-0089 PB-st-0094 PB-st-0095 PB-tsotsitaal-0006 PB-tsotsitaal-0007 PB-tsotsitaal-0051 PB-tsotsitaal-0071 PB-tsotsitaal-0093 PB-tsotsitaal-0094 PB-tsotsitaal-0095 PB-tsotsitaal-0099 PB-tsotsitaal-0119 PB-xh-0004 PB-zu-0077 PB-zu-0107 PB-zu-0119 |
| Source category mentions affectionate tease | 29 | PB-fanagalo-0052 PB-fanagalo-0054 PB-fanagalo-0055 PB-fanagalo-0056 PB-fanagalo-0057 PB-fanagalo-0059 PB-fanagalo-0061 PB-fanagalo-0064 PB-fanagalo-0068 PB-fanagalo-0071 PB-fanagalo-0073 PB-fanagalo-0076 PB-fanagalo-0077 PB-fanagalo-0078 PB-fanagalo-0079 PB-fanagalo-0081 PB-fanagalo-0084 PB-fanagalo-0086 PB-fanagalo-0088 PB-fanagalo-0091 PB-nso-0077 PB-nso-0087 PB-nso-0088 PB-xh-0057 PB-xh-0058 PB-xh-0064 PB-xh-0067 PB-xh-0069 PB-xh-0070 |
