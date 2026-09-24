---
id: H-004
title: Choose benign vocabulary sources and clear their licences
phase: 0
status: todo
owner: human
depends_on: []
---

## Goal

Decide which name lists, place-name gazetteers and word lists feed the benign vocabulary, with licences that allow commercial use.

## Checklist

- [ ] Candidate sources per language: first names, surnames, place names, common words, group-name staples (stokvel, burial society, church, school terms).
- [ ] Licence check recorded in `data/benign-vocab/SOURCES.md`.
- [ ] Review `data/candidates/profanitybench/benign-vocab.candidates.txt` (379 innocent English words that are literal translations of mild terms); useful as trap words for the golden set as well.
- [ ] Hand the approved list to the agents as an inbox answer; they write the importers.
