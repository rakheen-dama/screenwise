# 9. Restricted names

Restricted names are handled by a separate, fully deterministic path with no ML involvement, because legal decisions must be explainable and repeatable. A hit returns the category RESTRICTED_NAME with a reason code and is final at Tier 1.

| List type | Examples | Why |
| --- | --- | --- |
| Impersonation targets | SASSA, SARS, NSFAS, Home Affairs, SAPS, banks, political parties | Group names posing as institutions are a common fraud vector |
| Statutorily restricted words | "Bank" under the Banks Act; similar regulated terms | Use is restricted to registered entities |
| Protected marks and names | National team names, the Mandela name, FIFA and Olympic terms | Trademark and statutory protection |
| Client-specific brands | The client's own brand and its partners or competitors | Contractual or reputational |

The examples are illustrative. The legal team owns the content and should confirm each entry's legal basis; the system's job is to give them a safe way to manage it.

**Matching.** Entries go through the same normalisation as the lexicon, so an obfuscated bank name with a misspelt "official" still matches. Each entry has a match rule: exact, contains, or contains-with-qualifier. Qualifiers cut false positives: "bank" alone would block "Riverbank Runners" and "Food Bank Volunteers", so the rule can require whole-word matching and an exceptions list. Every normalised candidate is searched, and the rule is judged within one candidate: the name, its qualifier and "nothing else" for an exact entry all hold in the same reading of the text. An exception phrase cancels the hits of its own entry that it covers, wherever it is found. Each entry is reported once, as one signal with score 1.0. Names are indexed in their primary form, so a name curated with marks (as some Tshivenda, Sepedi and Afrikaans names are) matches input with the marks but not input without them; whether to index the mark-stripped reading too is a proposed follow-up of T-023, sharing T-047's mechanism.

**Permitted use.** Some clients will have legitimate users of a restricted name, such as an official bank staff group. The policy profile can carry an allow-list of verified owners, passed by the client as a claim, so the rule is skipped for them and the skip is recorded in the result. There is no claim field on the API in Phase 1: the list stays empty until a client needs it, and logging and storing a skip wait for that field (section 4, T-033).

**Governance**

- Edits need two people: one proposes, one approves.
- Every entry records its legal basis, owner and review date.
- Every change is replayed against recent traffic before activation, showing what would newly be blocked.
- The full history is retained for audit.
