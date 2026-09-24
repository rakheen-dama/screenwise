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

Record every source and its licence in `SOURCES.md` (task H-004). Validation (`./scripts/verify.sh`, or `./mvnw -pl screenwise-core test -Dtest=DataDirectoryValidationTest`) reports problems by file and line, never by token. It does not yet report tokens that are also lexicon terms; that check is proposed as a follow-up to T-004. When both apply, the lexicon wins unless an allow-phrase covers the context.
