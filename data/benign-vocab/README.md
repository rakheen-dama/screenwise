# Benign vocabulary (format confirmed in T-004)

One file per source and kind, for example `names-first-za.txt`, `places-za.txt`, `words-zu.txt`. UTF-8. A synthetic example lives in `../examples/benign-vocab-synthetic.txt`.

The file starts with a comment header, then lists one token per line:

```
# kind: WORD
# languages: zu|xh
# source: <where it came from>
# licence: <licence and link>
stokvel
society
```

## Header

| Key | Required | Values | Example | Who fills |
| --- | --- | --- | --- | --- |
| `kind` | yes | `NAME`, `PLACE`, `WORD` | `NAME` | Engineering lead |
| `languages` | yes | `\|`-separated language tags, as in the lexicon | `zu\|xh` | Engineering lead |
| `source` | yes | text | `Stats SA place names, 2022 release` | Engineering lead |
| `licence` | yes | text | `CC BY 4.0, <link>` | Engineering lead, after checking it (H-004) |

Only the comment lines before the first token count as the header. Other `# key: value` lines there are ordinary comments.

## Tokens

- One token per line: lower case, no spaces, no leading or trailing whitespace. Split a phrase such as "burial society" into its words.
- No duplicates within a file.
- Blank lines and lines starting with `#` are ignored.

Record every source and its licence in `SOURCES.md` (task H-004). Validation (`./scripts/verify.sh`, or `./mvnw -pl screenwise-core test -Dtest=DataDirectoryValidationTest`) reports problems by file and line, never by token. Tokens that are also the term or a variant of a lexicon entry are reported separately as findings (by file, line and entry id); they do not fail validation. When both apply, the lexicon wins unless an allow-phrase covers the context; for a universal term (`../lexicon/all.csv`) the finding is expected, since no allow-phrase can cover it.

A token is what the engine reads as one token of input: letters, digits and marks, with a single apostrophe or hyphen between two of them (`o'brien`, `jansen-van`), or one emoji or flag. Validation rejects a line that is not (`st.`, `'n`, `mary--jane`). The engine reads Afrikaans `'n klub` as `n` and `klub`, so list the article as `n`. The engine matches such a token whole in input, and also knows a joined input word whose parts are all listed. Stop words are listed like any other token. An emoji listed here counts as known; unlisted emoji are left out of coverage.
