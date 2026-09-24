#!/usr/bin/env bash
# Checks that this machine can run the dev and test stacks. Reports; never installs anything.
# T-006 completes this (extension check through a running prof-dev, port checks per OS).
set -uo pipefail
cd "$(dirname "$0")/.."
ok=0; bad=0
pass() { echo "  ok   $1"; ok=$((ok+1)); }
fail() { echo "  FAIL $1"; bad=$((bad+1)); }

echo "screenwise doctor"
v=$(java -version 2>&1 | grep -oE 'version "[0-9]+' | grep -oE '[0-9]+' || echo 0)
[[ "${v:-0}" -ge 25 ]] && pass "java $v" || fail "java 25 required (found ${v:-none})"
if [[ -x ./mvnw ]]; then pass "maven wrapper present"; elif command -v mvn >/dev/null; then pass "mvn on PATH (no ./mvnw: run 'mvn -N wrapper:wrapper')"; else fail "maven not found"; fi
command -v docker >/dev/null && docker info >/dev/null 2>&1 && pass "docker running" || fail "docker not running"
docker compose version >/dev/null 2>&1 && pass "docker compose v2" || fail "docker compose v2 missing"
nv=$(node -v 2>/dev/null | grep -oE '[0-9]+' | head -1 || echo 0)
[[ "${nv:-0}" -ge 22 ]] && pass "node $nv" || fail "node 22+ required for the e2e project (found ${nv:-none})"
command -v gh >/dev/null && pass "gh cli" || fail "gh cli missing (needed for PRs)"
command -v python3 >/dev/null && pass "python3" || fail "python3 missing (scripts/tasks.py)"
for p in 5432 5433 8081; do
  if (command -v lsof >/dev/null && lsof -iTCP:"$p" -sTCP:LISTEN >/dev/null 2>&1); then
    docker ps --format '{{.Names}} {{.Ports}}' | grep -q "prof-.*:$p->" && pass "port $p in use by a prof- stack" || fail "port $p in use by something else"
  else pass "port $p free"; fi
done
if docker ps --format '{{.Names}}' | grep -q '^prof-dev-postgres$'; then
  n=$(docker exec prof-dev-postgres psql -U screenwise -d screenwise -tAc "select count(*) from pg_extension where extname in ('pg_trgm','vector')" 2>/dev/null | tr -d ' ')
  [[ "$n" == "2" ]] && pass "prof-dev postgres has pg_trgm and vector" || fail "prof-dev postgres missing extensions (reset with: docker compose down -v && docker compose up --wait)"
else
  echo "  info prof-dev not running; start with: docker compose up --wait"
fi
echo "$ok ok, $bad failed"
[[ $bad -eq 0 ]]
