// Small latency probe: sequential requests against a running stack, then p50/p95/p99/max.
// Not the benchmark (T-038); one number to catch an order-of-magnitude problem early.
//
//   node e2e/load/p99.mjs                                  # POST /v1/screen on prof-test (from T-012)
//   node e2e/load/p99.mjs --method GET --path /actuator/health/liveness
//   node e2e/load/p99.mjs --requests 1000 --warmup 200 --base http://localhost:8081
//
// Defaults ask the stack's Keycloak for a client-a token (T-046) and use a synthetic benign name. Exits 1 if any
// measured request is not 2xx, so a broken endpoint cannot pass for a fast one.

import { parseArgs } from "node:util";

const { values } = parseArgs({
  options: {
    base: { type: "string", default: process.env.E2E_BASE_URL ?? "http://localhost:8081" },
    path: { type: "string", default: "/v1/screen" },
    method: { type: "string", default: "POST" },
    requests: { type: "string", default: "1000" },
    warmup: { type: "string", default: "100" },
    token: { type: "string" },
    text: { type: "string", default: "Riverbank Runners Club" },
  },
});

const requests = Number(values.requests);
const warmup = Number(values.warmup);
if (!Number.isInteger(requests) || requests < 1 || !Number.isInteger(warmup) || warmup < 0) {
  console.error("--requests must be a positive integer and --warmup a non-negative one");
  process.exit(2);
}
// Same request as e2e/tests/keycloak.ts (the source of truth for the realm's local secrets); an
// .mjs file cannot import the TypeScript one.
async function keycloakToken() {
  const keycloak = process.env.E2E_KEYCLOAK_URL ?? "http://localhost:8181";
  const res = await fetch(`${keycloak}/realms/screenwise/protocol/openid-connect/token`, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "client_credentials",
      client_id: "client-a",
      client_secret: "client-a-local-secret",
      scope: "screenwise.screen screenwise.read",
    }),
  });
  if (!res.ok) {
    console.error(`Keycloak refused a token: ${res.status}`);
    process.exit(2);
  }
  return (await res.json()).access_token;
}
const token = values.token ?? (await keycloakToken());
const url = new URL(values.path, values.base).toString();
const post = values.method.toUpperCase() === "POST";
const init = {
  method: values.method.toUpperCase(),
  headers: {
    Accept: "application/json",
    Authorization: `Bearer ${token}`,
    ...(post ? { "Content-Type": "application/json" } : {}),
  },
  ...(post ? { body: JSON.stringify({ text: values.text, textType: "GROUP_NAME", policyProfile: "default" }) } : {}),
};

async function once() {
  const start = performance.now();
  const res = await fetch(url, init);
  await res.arrayBuffer();
  return { ms: performance.now() - start, ok: res.ok, status: res.status };
}

for (let i = 0; i < warmup; i++) {
  await once();
}

const times = [];
const failures = new Map();
for (let i = 0; i < requests; i++) {
  const { ms, ok, status } = await once();
  times.push(ms);
  if (!ok) {
    failures.set(status, (failures.get(status) ?? 0) + 1);
  }
}

times.sort((a, b) => a - b);
// Nearest-rank percentile.
const pct = (p) => times[Math.min(times.length - 1, Math.ceil((p / 100) * times.length) - 1)];
const fmt = (ms) => `${ms.toFixed(2)} ms`;
console.log(`${init.method} ${url}: ${requests} requests after ${warmup} warm-up, sequential`);
console.log(`p50 ${fmt(pct(50))}  p95 ${fmt(pct(95))}  p99 ${fmt(pct(99))}  max ${fmt(times.at(-1))}`);
if (failures.size > 0) {
  console.error(`non-2xx responses: ${[...failures].map(([s, n]) => `${s} x${n}`).join(", ")}`);
  process.exit(1);
}
