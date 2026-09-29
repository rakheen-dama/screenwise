#!/usr/bin/env bash
# End-to-end gate: build the app image, start the prof-test stack, run the Playwright suite, tear down.
# Usage: ./scripts/e2e.sh [playwright args...]     e.g. ./scripts/e2e.sh --grep @smoke
#        E2E_BASE_URL=https://staging.example ./scripts/e2e.sh   (skip the stack, test a running system)
#        KEEP_STACK=1 ./scripts/e2e.sh                            (leave prof-test up for debugging)
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/lib/prof-test.sh
trap prof_test_down EXIT

prof_test_up e2e

cd e2e
# Reinstall when the lockfile is newer than the installed modules (npm ci recreates node_modules).
if [[ ! -d node_modules || package-lock.json -nt node_modules ]]; then npm ci --no-audit --no-fund; fi
npx playwright install --with-deps chromium > "$OUT/playwright-install.log" 2>&1 || npx playwright install chromium
npx playwright test "$@"

# A full run on a stack this script started ends with the capacity profile's burst (T-038): 50 requests a second
# for a minute, zero failures and the API latency limits of perf/thresholds.json. Never against a system named by
# E2E_BASE_URL, and not for a filtered run. The whole profile is ./scripts/perf.sh api.
if [[ -n "$STARTED_STACK" && $# -eq 0 ]]; then
  # TEMPORARY (T-038): the whole profile once, for CI evidence; the next commit returns to --phases burst.
  PERF_MACHINE="GitHub ubuntu-latest" node load/load.mjs --out "$OUT/perf/api.json"
fi
