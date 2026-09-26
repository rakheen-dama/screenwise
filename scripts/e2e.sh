#!/usr/bin/env bash
# End-to-end gate: build the app image, start the prof-test stack, run the Playwright suite, tear down.
# Usage: ./scripts/e2e.sh [playwright args...]     e.g. ./scripts/e2e.sh --grep @smoke
#        E2E_BASE_URL=https://staging.example ./scripts/e2e.sh   (skip the stack, test a running system)
#        KEEP_STACK=1 ./scripts/e2e.sh                            (leave prof-test up for debugging)
set -euo pipefail
cd "$(dirname "$0")/.."
ROOT="$PWD"
# Absolute paths: the cleanup trap runs after the cd into e2e/ below.
COMPOSE=(docker compose -f "$ROOT/docker-compose.test.yml")
OUT="$ROOT/e2e/output"
mkdir -p "$OUT"
STARTED_STACK=""

cleanup() {
  if [[ -n "$STARTED_STACK" ]]; then
    if [[ -z "${KEEP_STACK:-}" ]]; then
      # Stop first, so the collected log shows the graceful shutdown and the writer's drain.
      "${COMPOSE[@]}" stop app >/dev/null 2>&1 || true
    fi
    "${COMPOSE[@]}" logs --no-color app > "$OUT/app.log" 2>&1 || true
    if [[ -z "${KEEP_STACK:-}" ]]; then
      "${COMPOSE[@]}" down --volumes --remove-orphans >/dev/null 2>&1 || true
    fi
  fi
}
trap cleanup EXIT

if [[ -z "${E2E_BASE_URL:-}" ]]; then
  # A previous interrupted run may have left the stack up.
  "${COMPOSE[@]}" down --volumes --remove-orphans >/dev/null 2>&1 || true
  # A fresh signing key pair for the test issuer every run (T-036): no key lives in the repo.
  node "$ROOT/e2e/scripts/keygen.mjs"
  echo "e2e: building image and starting prof-test"
  STARTED_STACK=1
  if ! "${COMPOSE[@]}" up --build --wait --wait-timeout 180; then
    echo "e2e: stack failed to start; container logs follow"
    "${COMPOSE[@]}" logs --no-color > "$OUT/stack-startup.log" 2>&1 || true
    tail -50 "$OUT/stack-startup.log"
    exit 1
  fi
  export E2E_BASE_URL="http://localhost:8081"
fi

cd e2e
# Reinstall when the lockfile is newer than the installed modules (npm ci recreates node_modules).
if [[ ! -d node_modules || package-lock.json -nt node_modules ]]; then npm ci --no-audit --no-fund; fi
npx playwright install --with-deps chromium > "$OUT/playwright-install.log" 2>&1 || npx playwright install chromium
npx playwright test "$@"
