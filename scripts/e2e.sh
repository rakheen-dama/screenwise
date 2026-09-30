#!/usr/bin/env bash
# End-to-end gate: build the app image, start the prof-test stack, run the Playwright suite, tear down.
# Usage: ./scripts/e2e.sh [playwright args...]     e.g. ./scripts/e2e.sh --grep @smoke
#        E2E_BASE_URL=https://staging.example ./scripts/e2e.sh   (skip the stack, test a running system)
#        KEEP_STACK=1 ./scripts/e2e.sh                            (leave prof-test up for debugging)
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/lib/prof-test.sh
source scripts/lib/prof-staging.sh
trap 'prof_test_down; prof_staging_down' EXIT

prof_test_up e2e

cd e2e
# Reinstall when the lockfile is newer than the installed modules (npm ci recreates node_modules).
if [[ ! -d node_modules || package-lock.json -nt node_modules ]]; then npm ci --no-audit --no-fund; fi
npx playwright install --with-deps chromium > "$OUT/playwright-install.log" 2>&1 || npx playwright install chromium
npx playwright test "$@"

# A full run on a stack this script started goes on to three more gates. Never against a system named
# by E2E_BASE_URL, and not for a filtered run. CI passes no arguments on purpose: adding any (a
# reporter flag, say) would drop all three.
if [[ -n "$STARTED_STACK" && $# -eq 0 ]]; then
  # The capacity profile's burst (T-038): 50 requests a second for a minute, zero failures and the API
  # latency limits of perf/thresholds.json. The whole profile is ./scripts/perf.sh api.
  node load/load.mjs --phases burst --out "$OUT/perf/api-burst.json"

  # The image's advisory scan (T-039): a critical advisory with a fix fails the run.
  scan_image screenwise-app:e2e

  # The same image as a deployment runs it (T-039): prof-staging, profile prod, behind the proxy.
  # The full suite needs the e2e profile's fixtures, so only @smoke and @staging run here. The list
  # reporter keeps the full run's HTML report in playwright-report.
  prof_staging_up screenwise-app:e2e
  E2E_BASE_URL=http://localhost:8082 E2E_KEYCLOAK_URL=http://localhost:8182 E2E_PROXY_URL=http://localhost:8092 \
    npx playwright test --project api --grep "@smoke|@staging" --reporter list
fi
