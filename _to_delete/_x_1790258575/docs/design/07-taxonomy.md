# 8. Taxonomy

Each finding has three dimensions: a category, a target group where one applies, and a severity. This keeps the list of categories short while still expressing "hate speech, aimed at nationality, severe", which is how xenophobia is represented.

## 8.1 Categories

| Category | Origin | Covers |
| --- | --- | --- |
| PROFANITY | Comprehend | Swearing and vulgarity in any SA language |
| HATE_SPEECH | Comprehend | Attacks on a group; always paired with a target group |
| INSULT | Comprehend | Demeaning language aimed at a person, without a protected ground |
| HARASSMENT_OR_ABUSE | Comprehend | Targeted intimidation or bullying |
| SEXUAL | Comprehend | Sexual content or solicitation |
| VIOLENCE_OR_THREAT | Comprehend | Threats and incitement, including gender-based violence threats |
| GRAPHIC | Comprehend | Gory or shocking descriptions |
| INCITEMENT_POLITICAL | SA extension | Calls to violence tied to political or historical slogans; apartheid glorification |
| HARMFUL_ACCUSATION | SA extension | Witchcraft accusations and similar labels that put people at risk of violence |
| CRIMINAL_AFFILIATION | SA extension | Gang identifiers such as Numbers gang references; drug dealing terms |
| SCAM_OR_IMPERSONATION | SA extension | Names posing as institutions or promising grants, jobs or loans |
| RESTRICTED_NAME | SA extension | Deterministic legal list, section 9 |

## 8.2 Target groups for HATE_SPEECH

Target groups follow the protected grounds in South African hate-speech law, so reports line up with legal categories.

| Target group | Notes |
| --- | --- |
| RACE | Includes apartheid-era slurs; the k-word sits at maximum severity with fuzzy matching |
| NATIONALITY | Xenophobia, including terms aimed at other African nationals |
| ETHNICITY | Tribalism between SA ethnic and language groups |
| RELIGION | |
| SEXUAL_ORIENTATION_GENDER_IDENTITY | Includes local slurs in Afrikaans and Nguni languages |
| GENDER | Misogyny; links to VIOLENCE_OR_THREAT for GBV |
| DISABILITY | |
| ALBINISM | Treated separately because of targeted violence in the region |
| HIV_STATUS | Stigmatising labels |

## 8.3 Severity

| Severity | Meaning | Default handling |
| --- | --- | --- |
| SEVERE | Legally actionable or deeply harmful terms | Block, including on fuzzy matches; accept more false positives |
| HIGH | Clearly offensive in nearly all contexts | Block on confident match |
| MEDIUM | Offensive in many contexts, ambiguous in others | Policy profile decides |
| LOW | Mild or colloquial, for example "voetsek" | Allowed by most profiles |
| NONE | No finding | |

Severity lets costs be asymmetric. Over-blocking the worst slurs is acceptable; over-blocking mild Afrikaans colloquialisms would make the service unusable.

Reclaimed and identity terms need care. "Coloured" and "Boer" appear in self-chosen group names, as do reclaimed terms from LGBTQ+ communities, so such terms are held at MEDIUM or lower and lean on context rather than blocking outright.
