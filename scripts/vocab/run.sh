#!/usr/bin/env bash
# Benign-vocabulary importers (T-044): runs one source's importer on core's test class path.
# Usage: scripts/vocab/run.sh <geonames|osm|wikidata|nchlt|leipzig|hunspell|all> [--refresh]
#   Downloads each pinned file in scripts/vocab/pins.tsv into $SCREENWISE_VOCAB_CACHE
#   (default ~/.cache/screenwise-vocab), refuses one whose SHA-256 differs from its pin, and writes
#   data/benign-vocab/. --refresh re-pins what each source serves today first. See scripts/vocab/README.md.
# Never part of verify.sh: it needs the network. The importers' tests run in verify, offline.
set -euo pipefail
cd "$(dirname "$0")/../.."

if [[ $# -lt 1 || $# -gt 2 ]]; then
  echo "usage: $0 <geonames|osm|wikidata|nchlt|leipzig|hunspell|all> [--refresh]" >&2
  exit 2
fi
if [[ -x ./mvnw ]]; then MVN=./mvnw; else MVN=mvn; fi

"$MVN" -B -q -Pvocab -pl screenwise-core process-test-classes \
  -Dvocab.main=za.co.screenwise.core.vocabimport.VocabImport -Dvocab.args="$*"
