# Benign vocabulary (draft format, confirmed in T-004)

One file per source and kind, for example `names-first-za.txt`, `places-za.txt`, `words-zu.txt`. One token per line, UTF-8, lower case, `#` starts a comment. The first lines of each file are a comment header:

```
# kind: NAME | PLACE | WORD
# languages: zu|xh
# source: <where it came from>
# licence: <licence and link>
```

Record every source and its licence in `SOURCES.md` (task H-004). A token that is also a lexicon term is reported by validation; the lexicon wins unless an allow-phrase covers the context.
