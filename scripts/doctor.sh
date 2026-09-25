#!/usr/bin/env bash
# Checks that this machine can run the dev and test stacks. Reports; never installs or fixes anything.
# Usage: ./scripts/doctor.sh [--no-stack]
#   --no-stack  do not start prof-dev to check the Postgres extensions
# If prof-dev is not running, the doctor starts it (saying so), checks it, and stops it again.
# What each failure means and how to fix it: docs/runbook/prerequisites.md
set -uo pipefail
cd "$(dirname "$0")/.."
ok=0; bad=0
pass() { echo "  ok   $1"; ok=$((ok+1)); }
fail() { echo "  FAIL $1"; bad=$((bad+1)); }
info() { echo "  info $1"; }

stack=1
case "${1:-}" in
  "") ;;
  --no-stack) stack=0 ;;
  *) echo "usage: $0 [--no-stack]" >&2; exit 2 ;;
esac

echo "screenwise doctor"
v=$(java -version 2>&1 | grep -oE 'version "[0-9]+' | grep -oE '[0-9]+' || true)
[[ "${v:-0}" -ge 25 ]] && pass "java $v" || fail "java 25 required (found ${v:-none})"
if [[ -x ./mvnw ]]; then pass "maven wrapper present"; elif command -v mvn >/dev/null; then pass "mvn on PATH (no ./mvnw: run 'mvn -N wrapper:wrapper')"; else fail "maven not found"; fi
nv=$(node -v 2>/dev/null | grep -oE '[0-9]+' | head -1 || true)
[[ "${nv:-0}" -ge 22 ]] && pass "node $nv" || fail "node 22+ required for the e2e project (found ${nv:-none})"
command -v gh >/dev/null && pass "gh cli" || fail "gh cli missing (needed for PRs)"
command -v python3 >/dev/null && pass "python3" || fail "python3 missing (scripts/tasks.py)"

# Everything after this needs the daemon; with it down, the one failure should name Docker.
docker_up=0
if ! command -v docker >/dev/null; then
  fail "docker not installed"
elif ! docker info >/dev/null 2>&1; then
  fail "docker is not running (start Docker Desktop or the docker daemon)"
else
  docker_up=1; pass "docker running"
  docker compose version >/dev/null 2>&1 && pass "docker compose v2" || fail "docker compose v2 missing"
fi

# 0: something listens on the port; 1: nothing does; 2: no tool to tell.
listening() {
  if command -v lsof >/dev/null; then lsof -iTCP:"$1" -sTCP:LISTEN >/dev/null 2>&1
  elif command -v ss >/dev/null; then ss -ltnH "sport = :$1" 2>/dev/null | grep -q .
  else return 2; fi
}
for p in 5432 5433 8081; do
  listening "$p"; rc=$?
  if [[ $rc -eq 2 ]]; then fail "port $p not checked (install lsof or ss)"
  elif [[ $rc -ne 0 ]]; then pass "port $p free"
  elif [[ $docker_up -eq 0 ]]; then fail "port $p in use (owner unknown: docker is not running)"
  elif docker ps --format '{{.Names}} {{.Ports}}' | grep -qE "^prof-(dev|test)-[^ ]+ .*:$p->"; then
    pass "port $p in use by a prof- stack"
  else fail "port $p in use by something else"; fi
done

check_extensions() {
  local n
  n=$(docker exec prof-dev-postgres psql -U screenwise -d screenwise -tAc \
    "select count(*) from pg_extension where extname in ('pg_trgm','vector')" 2>/dev/null | tr -d ' ')
  [[ "$n" == "2" ]] && pass "prof-dev postgres has pg_trgm and vector" \
    || fail "prof-dev postgres missing extensions (reset with: docker compose down -v && docker compose up --wait)"
}
if [[ $docker_up -eq 0 ]]; then
  info "prof-dev extension check skipped: docker is not running"
elif docker ps --format '{{.Names}}' | grep -q '^prof-dev-postgres$'; then
  check_extensions
elif [[ $stack -eq 0 ]]; then
  info "prof-dev extension check skipped (--no-stack)"
else
  info "prof-dev not running; starting it to check the extensions (docker compose up --wait)"
  if docker compose up --wait --wait-timeout 120 >/dev/null 2>&1; then
    check_extensions
  else
    fail "prof-dev did not become healthy (see: docker compose logs postgres)"
  fi
  info "stopping prof-dev again (data volume kept)"
  docker compose down >/dev/null 2>&1 || true
fi

echo "$ok ok, $bad failed"
[[ $bad -eq 0 ]]
