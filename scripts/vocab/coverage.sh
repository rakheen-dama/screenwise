#!/usr/bin/env bash
# Golden-set coverage of the repository's benign vocabulary (T-044): token coverage and verdicts per
# language on the curated and the synthetic golden set. Aggregates only; never item text or ids.
# Run it before and after an import and put both tables in the PR.
set -euo pipefail
cd "$(dirname "$0")/../.."
if [[ -x ./mvnw ]]; then MVN=./mvnw; else MVN=mvn; fi

"$MVN" -B -q -Pvocab -pl screenwise-core process-test-classes \
  -Dvocab.main=za.co.screenwise.core.vocabimport.GoldenSetCoverage -Dvocab.args=
