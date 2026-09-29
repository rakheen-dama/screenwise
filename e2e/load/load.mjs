// API load test (T-038): the capacity profile of design section 1 against a running stack, held to
// perf/thresholds.json. Each phase sends requests at a fixed rate whether or not earlier ones have answered
// (open loop), and times each from when it was due, not from when it went out: a slow answer cannot hide the
// requests queued behind it. Every text is a distinct synthetic group name, so the result cache answers none.
//
//   node e2e/load/load.mjs                         # prof-test on :8081 (scripts/perf.sh api starts it); another
//                                                  # system only when named with --base
//   node e2e/load/load.mjs --quick                 # 10 s per phase: checks the harness, not the service
//   node e2e/load/load.mjs --phases burst          # one phase of the profile (scripts/e2e.sh runs this one)
//   node e2e/load/load.mjs --out e2e/output/perf/api.json --base http://localhost:8081
//
// Exits 1 on a breach: any phase's p50 or p99 over its limit, or more failed requests than allowed.

import { mkdir, readFile, writeFile } from "node:fs/promises";
import os from "node:os";
import { dirname } from "node:path";
import { fileURLToPath } from "node:url";
import { parseArgs } from "node:util";
import { keycloakToken, percentile } from "./common.mjs";

const { values } = parseArgs({
  options: {
    // Not E2E_BASE_URL: a variable left over from Playwright work must not aim thousands of requests elsewhere.
    base: { type: "string", default: "http://localhost:8081" },
    thresholds: { type: "string", default: fileURLToPath(new URL("../../perf/thresholds.json", import.meta.url)) },
    out: { type: "string" },
    warmup: { type: "string", default: "300" },
    phases: { type: "string" },
    quick: { type: "boolean", default: false },
    seed: { type: "string", default: "38" },
  },
});

const limits = JSON.parse(await readFile(values.thresholds, "utf8")).api;
const only = values.phases?.split(",");
const phases = limits.profile
  .filter((p) => !only || only.includes(p.phase))
  .map((p) => ({ ...p, seconds: values.quick ? Math.min(10, p.seconds) : p.seconds }));
if (phases.length === 0) {
  console.error(`no phase of the profile is named in --phases ${values.phases}`);
  process.exit(2);
}
const url = new URL("/v1/screen", values.base).toString();
const token = await keycloakToken();
const names = groupNames(Number(values.seed));

// Warm the JIT with names the measured phases never send.
for (let i = 0; i < Number(values.warmup); i++) {
  await screen(names.next());
}

// The report is published as a CI artefact: never with credentials a --base URL might carry.
const reported = new URL(url);
reported.username = "";
reported.password = "";
const report = { machine: machine(), url: reported.toString(), phases: [], breaches: [] };
const { label, cpu, processors, memoryGiB } = report.machine;
console.log(`machine: ${label}, ${cpu}, ${processors} processors, ${memoryGiB} GiB`);
let errors = 0;
for (const phase of phases) {
  const result = await run(phase);
  errors += result.errors;
  report.phases.push(result);
  console.log(
    `${phase.phase}: ${result.requests} requests at ${phase.perSecond}/s over ${phase.seconds} s (achieved ` +
      `${result.achievedPerSecond.toFixed(1)}/s): p50 ${ms(result.p50Millis)}  p95 ${ms(result.p95Millis)}  ` +
      `p99 ${ms(result.p99Millis)}  max ${ms(result.maxMillis)}  errors ${result.errors}  ` +
      `verdicts ${JSON.stringify(result.verdicts)}`,
  );
  if (result.p50Millis > limits.p50Millis) {
    report.breaches.push(`${phase.phase}: p50 ${ms(result.p50Millis)} is over ${limits.p50Millis} ms`);
  }
  if (result.p99Millis > limits.p99Millis) {
    report.breaches.push(`${phase.phase}: p99 ${ms(result.p99Millis)} is over ${limits.p99Millis} ms`);
  }
}
if (errors > limits.maxErrors) {
  report.breaches.push(`${errors} failed requests, more than ${limits.maxErrors}`);
}

if (values.out) {
  await mkdir(dirname(values.out), { recursive: true });
  await writeFile(values.out, JSON.stringify(report, null, 2) + "\n");
}
for (const breach of report.breaches) {
  console.error(`BREACH: ${breach}`);
}
if (report.breaches.length > 0) {
  process.exit(1);
}
console.log(`perf api: OK, every phase within p50 ${limits.p50Millis} ms and p99 ${limits.p99Millis} ms, ${errors} errors`);

async function run(phase) {
  const count = phase.perSecond * phase.seconds;
  const interval = 1000 / phase.perSecond;
  const latencies = [];
  const failures = {};
  const verdicts = {};
  const inFlight = [];
  const start = performance.now();
  for (let i = 0; i < count; i++) {
    const due = start + i * interval;
    const wait = due - performance.now();
    if (wait > 0) {
      await new Promise((resolve) => setTimeout(resolve, wait));
    }
    inFlight.push(
      screen(names.next()).then(({ ok, status, verdict }) => {
        latencies.push(performance.now() - due);
        if (ok) {
          verdicts[verdict] = (verdicts[verdict] ?? 0) + 1;
        } else {
          failures[status] = (failures[status] ?? 0) + 1;
        }
      }),
    );
  }
  await Promise.all(inFlight);
  const elapsed = (performance.now() - start) / 1000;
  latencies.sort((a, b) => a - b);
  const failed = Object.values(failures).reduce((a, b) => a + b, 0);
  if (failed > 0) {
    console.error(`${phase.phase}: failed requests by status ${JSON.stringify(failures)}`);
  }
  return {
    phase: phase.phase,
    perSecond: phase.perSecond,
    seconds: phase.seconds,
    requests: count,
    achievedPerSecond: count / elapsed,
    p50Millis: percentile(latencies, 50),
    p95Millis: percentile(latencies, 95),
    p99Millis: percentile(latencies, 99),
    maxMillis: latencies.at(-1),
    errors: failed,
    failures,
    verdicts,
  };
}

async function screen(text) {
  try {
    const res = await fetch(url, {
      method: "POST",
      headers: { Accept: "application/json", "Content-Type": "application/json", Authorization: `Bearer ${token}` },
      body: JSON.stringify({ text, textType: "GROUP_NAME", policyProfile: "default" }),
      signal: AbortSignal.timeout(10_000),
    });
    const body = await res.json().catch(() => ({}));
    return { ok: res.ok, status: res.status, verdict: body.verdict };
  } catch (e) {
    return { ok: false, status: e.name === "TimeoutError" ? "timeout" : "network" };
  }
}

// Distinct synthetic group names from a seeded generator: seed-vocabulary words, invented words, numbers and
// emoji, and in about one name in six a synthetic term from data/examples that the engine must catch. Never real
// terms (docs/standards/sensitive-content.md).
function groupNames(seed) {
  let state = seed >>> 0;
  const random = () => {
    // mulberry32
    state = (state + 0x6d2b79f5) >>> 0;
    let t = state;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
  const pick = (list) => list[Math.floor(random() * list.length)];
  const known = ["Stokvel", "Society", "Runners", "Club", "Riverbank", "stokvel", "society", "runners", "club"];
  const extras = ["FC", "2026", "SA", "#1", "⚽", "🎉", "&"];
  const flagged = ["zzbadword", "zzb4dword", "zzbadwerd", "zzmild", "zzroot", "zzbrand", "zzagency", "zzslurlongterm"];
  const syllables = ["ka", "lo", "mi", "ne", "su", "ta", "vu", "ze", "bo", "ri", "an", "el"];
  const invented = () => {
    let word = "";
    const length = 2 + Math.floor(random() * 3);
    for (let i = 0; i < length; i++) word += pick(syllables);
    return random() < 0.5 ? word[0].toUpperCase() + word.slice(1) : word;
  };
  const seen = new Set();
  return {
    next() {
      for (;;) {
        const words = 1 + Math.floor(random() * 3) + Math.floor(random() * 4);
        const flaggedAt = random() < 1 / 6 ? Math.floor(random() * words) : -1;
        const parts = [];
        for (let w = 0; w < words; w++) {
          const roll = random();
          parts.push(w === flaggedAt ? pick(flagged) : roll < 0.4 ? pick(known) : roll < 0.9 ? invented() : pick(extras));
        }
        const name = [...parts.join(" ")].slice(0, 100).join("").trim();
        if (name && !seen.has(name)) {
          seen.add(name);
          return name;
        }
      }
    },
  };
}

function machine() {
  const cpus = os.cpus();
  return {
    label: process.env.PERF_MACHINE ?? (process.env.GITHUB_ACTIONS ? "GitHub Actions runner" : "unlabelled"),
    os: `${os.type()} ${os.release()} ${os.arch()}`,
    processors: cpus.length,
    cpu: cpus[0]?.model ?? "unknown",
    memoryGiB: Math.round(os.totalmem() / 2 ** 30),
    node: process.version,
  };
}

function ms(value) {
  return `${value.toFixed(2)} ms`;
}
