#!/usr/bin/env python3
"""Generate the confusable-folding table in screenwise-core (ADR 0009).

Usage: python3 scripts/confusables.py path/to/confusables.txt > table.txt

Input is Unicode's confusables.txt from https://www.unicode.org/Public/security/latest/ (the
versioned directories are not served); its "# Version:" header names the Unicode version.
Output is the body of the two arrays in Confusables.java, one line per entry, sources sorted, headed
by the SHA-256 of the input so a table can be traced to the file it came from.

Rules, so that a reviewer can check the table against the file by hand:

- Only single-code-point sources whose skeleton is a single ASCII letter are kept.
- Sources come from the Cyrillic (U+0400 to U+052F) and Greek (U+0370 to U+03FF) blocks. Other
  scripts do not appear in South African short names; the JDK's NFKC already folds fullwidth,
  enclosed, mathematical and ligature forms.
- confusables.txt maps every look-alike of an identifier to one prototype, so the capital letters
  I (Latin, Cyrillic U+0406, Cyrillic palochka U+04C0, Greek U+0399) all map to a lowercase l.
  Screenwise lower-cases after folding, so an uppercase source that the file sends to l is sent
  to I instead, and ends up as i.
- Three Latin letters that NFKC leaves alone but that read as ASCII are added by hand: dotless i
  (U+0131), script g (U+0261) and dotless j (U+0237).
"""

import hashlib
import sys
import unicodedata

CYRILLIC = range(0x0400, 0x0530)
GREEK = range(0x0370, 0x0400)
EXTRA = {0x0131: "i", 0x0237: "j", 0x0261: "g"}


def entries(path):
    table = dict(EXTRA)
    with open(path, encoding="utf-8-sig") as file:
        for line in file:
            line = line.split("#")[0].strip()
            if not line:
                continue
            parts = [part.strip() for part in line.split(";")]
            sources, targets = parts[0].split(), parts[1].split()
            if len(sources) != 1 or len(targets) != 1:
                continue
            code_point, letter = int(sources[0], 16), chr(int(targets[0], 16))
            if not ("a" <= letter <= "z" or "A" <= letter <= "Z"):
                continue
            if code_point not in CYRILLIC and code_point not in GREEK:
                continue
            if letter == "l" and unicodedata.category(chr(code_point)) == "Lu":
                letter = "I"
            table[code_point] = letter
    return sorted(table.items())


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    table = entries(sys.argv[1])
    with open(sys.argv[1], "rb") as file:
        print(f"// confusables.txt sha256 {hashlib.sha256(file.read()).hexdigest()}")
    print("// SOURCES")
    for code_point, letter in table:
        name = unicodedata.name(chr(code_point), "?")
        print(f"        0x{code_point:04X}, // {name} -> {letter}")
    print("// TARGETS")
    for code_point, letter in table:
        print(f"        '{letter}',")
    print(f"// {len(table)} entries", file=sys.stderr)


if __name__ == "__main__":
    main()
