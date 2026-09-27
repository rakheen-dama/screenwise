import { execFileSync } from "node:child_process";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { CLIENTS, PROF_TEST_URL, composeTest, expect, hasProfTestDb, screen, sql, test, uuid } from "../fixtures";

// ADR 0011 (T-034): the first call never waits on the database, a stored decision read while the
// database is away is 503 (never 404), and decisions answered meanwhile are written once it is back.
// Only prof-test can pause its database, so the file is skipped elsewhere. The spec unpauses in
// `finally`, so later specs find the stack healthy.

const P99 = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../../load/p99.mjs");
const BUDGET_MS = 50;
const WARMUP = 50;
const REQUESTS = 300;

const asA = { Authorization: `Bearer ${CLIENTS.a.token}` };

function decisionCount(): number {
  return Number(sql("select count(*) from decision"));
}

test.describe("decision writer while the database is paused @writer", () => {
  test.skip(!hasProfTestDb, "needs the prof-test stack");
  test.setTimeout(240_000);

  test("screening stays within budget, a stored decision is 503, and every decision lands after unpause", async ({
    request,
  }) => {
    const stored = (await (await screen(request, "Riverbank Runners Club")).json()).decisionId as string;
    await expect
      .poll(() => sql(`select count(*) from decision where id = '${uuid(stored)}'`), { timeout: 30_000 })
      .toBe("1");
    const before = decisionCount();

    composeTest("pause", "postgres");
    try {
      // 350 decisions against a 10,000 queue: the queue holds them all, so no call may fail. The
      // probe exits non-zero on any non-2xx answer, which throws here.
      const out = execFileSync(
        "node",
        [P99, "--requests", String(REQUESTS), "--warmup", String(WARMUP), "--base", PROF_TEST_URL],
        { encoding: "utf8" },
      );
      const p99 = Number(/p99 ([\d.]+) ms/.exec(out)?.[1]);
      expect(p99, out).toBeLessThan(BUDGET_MS);

      const read = await request.get(`/v1/decisions/${stored}`, { headers: asA });
      expect(read.status()).toBe(503);
      expect(read.headers()["content-type"]).toContain("application/problem+json");
      expect(read.headers()["retry-after"]).toBe("10");
    } finally {
      composeTest("unpause", "postgres");
    }

    await expect.poll(decisionCount, { timeout: 120_000, intervals: [2_000] }).toBe(before + WARMUP + REQUESTS);
    const readAgain = await request.get(`/v1/decisions/${stored}`, { headers: asA });
    expect(readAgain.status()).toBe(200);
  });
});
