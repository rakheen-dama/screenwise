import { spawnSync } from "node:child_process";
import { randomInt } from "node:crypto";
import type { APIRequestContext, Page } from "@playwright/test";
import { test, expect, CLIENTS, CONSOLE_USERS, FIXTURE, screen, hasProfTestDb, asOps } from "../fixtures";

// Phase 1 exit criterion (T-037): screened text never reaches a log line at INFO or above, nor a
// metric label. A unique marker goes through every path that handles text, then the real app log
// and the Prometheus scrape are searched for it.

const asA = { Authorization: `Bearer ${CLIENTS.a.token}` };

/** Letters only: a digit would be leet-folded, and the marker must stay unknown so the text is REVIEW. */
function marker(): string {
  const suffix = Array.from({ length: 10 }, () => String.fromCharCode(97 + randomInt(26)));
  return `zzmark${suffix.join("")}`;
}

/** Everything the app container has written, stdout and stderr. */
function appLog(): string[] {
  const logs = spawnSync("docker", ["logs", "prof-test-app"], { encoding: "utf8", maxBuffer: 256 * 1024 * 1024 });
  expect(logs.status, logs.stderr).toBe(0);
  return `${logs.stdout}\n${logs.stderr}`.split("\n").filter((line) => line.trim() !== "");
}

type LogLine = { log?: { level?: string }; message?: string; traceId?: string; spanId?: string };

function parse(line: string): LogLine | undefined {
  try {
    return JSON.parse(line) as LogLine;
  } catch {
    return undefined;
  }
}

async function scrape(request: APIRequestContext): Promise<string> {
  // Operators and the scraper only (T-036); only the e2e profile exposes it.
  const res = await request.get("/actuator/prometheus", { headers: { ...asOps(), Accept: "text/plain" } });
  expect(res.status()).toBe(200);
  return res.text();
}

/** The value of one series, 0 when absent. */
function sample(scrapeText: string, series: string): number {
  const line = scrapeText.split("\n").find((l) => l.startsWith(`${series} `));
  return line ? Number(line.slice(series.length + 1)) : 0;
}

async function login(page: Page) {
  await page.goto("/admin/login");
  await page.getByLabel("Username").fill(CONSOLE_USERS.reviewer.username);
  await page.getByLabel("Password").fill(CONSOLE_USERS.reviewer.password);
  await page.getByRole("button", { name: "Sign in" }).click();
  await expect(page).toHaveURL(/\/admin(\/|$)/);
}

test.describe("redaction @redaction", () => {
  test.skip(!hasProfTestDb, "reads the prof-test app container's log");

  test("a marker screened, deep-reviewed and resolved in the console reaches no INFO+ log line and no metric label", async ({
    page,
    request,
  }) => {
    const token = marker();
    const before = await scrape(request);

    // First call: unknown tokens go to REVIEW under the uncertainty rule.
    const screened = await screen(request, `${token} plonk`);
    expect(screened.status()).toBe(200);
    const decision = await screened.json();
    expect(decision.verdict).toBe("REVIEW");
    // A BLOCK too, so a category counter moves; it carries no marker.
    const blocked = await (await screen(request, FIXTURE.highTerm)).json();
    expect(blocked.verdict).toBe("BLOCK");

    // Deep review: the fake provider escalates to the human queue.
    const deep = await request.post(`/v1/decisions/${decision.decisionId}/deep-review?mode=sync`, { headers: asA });
    expect((await deep.json()).verdict).toBe("ESCALATED");

    // Console: the reviewer sees the text (that is the job) and resolves it.
    await login(page);
    await page.goto("/admin/queue");
    const row = page.getByTestId(`queue-item-${decision.decisionId}`);
    await expect(row).toContainText(token);
    await row.getByRole("button", { name: "Allow" }).click();
    await expect(row).toBeHidden();

    // Logs: nothing at INFO, WARN or ERROR carries the marker, and a line that is not structured
    // (no level to judge it by) must not carry it either.
    const lines = appLog();
    const leaks = lines.filter((line) => {
      if (!line.includes(token)) {
        return false;
      }
      const level = parse(line)?.log?.level;
      return level === undefined || ["INFO", "WARN", "ERROR"].includes(level);
    });
    expect(leaks).toEqual([]);

    // The decision's DEBUG line carries the request's trace and span ids: logs join traces by decision.
    const decisionLine = lines.map(parse).find((l) => l?.message?.startsWith(`Decision ${decision.decisionId}:`));
    expect(decisionLine?.message).not.toContain(token);
    expect(decisionLine?.traceId).toMatch(/^[0-9a-f]{32}$/);
    expect(decisionLine?.spanId).toMatch(/^[0-9a-f]{16}$/);

    // Metrics: the marker is in no label, and the first call's meters moved.
    const after = await scrape(request);
    expect(after).not.toContain(token);
    const delta = (series: string) => sample(after, series) - sample(before, series);
    expect(delta('screenwise_screen_decisions_total{text_type="GROUP_NAME",verdict="REVIEW"}')).toBe(1);
    expect(delta('screenwise_screen_decisions_total{text_type="GROUP_NAME",verdict="BLOCK"}')).toBe(1);
    expect(delta('screenwise_screen_reasons_total{reason="UNCERTAIN"}')).toBe(1);
    expect(delta('screenwise_screen_categories_total{category="PROFANITY"}')).toBe(1);
    expect(delta('screenwise_screen_engine_seconds_count{text_type="GROUP_NAME"}')).toBe(2);
    expect(after).toMatch(/^screenwise_screen_engine_seconds_bucket\{text_type="GROUP_NAME",le="[^"]+"\} /m);
    expect(delta('http_server_requests_seconds_count{error="none",exception="none",method="POST",outcome="SUCCESS",status="200",uri="/v1/screen"}')).toBe(2);
    // Snapshot gauges: the served lexicon version and how old the snapshot is.
    expect(sample(after, "screenwise_snapshot_lexicon_version")).toBeGreaterThanOrEqual(1);
    expect(after).toMatch(/^screenwise_snapshot_age_seconds \d/m);
    expect(after).toMatch(/^screenwise_snapshot_check_age_seconds \d/m);
  });

  test("a client cannot choose the trace id our logs carry, by W3C or B3 headers", async ({ request }) => {
    const planted = "0af7651916cd43dd8448eb211c80319c";
    const res = await request.post("/v1/screen", {
      headers: {
        ...asA,
        traceparent: `00-${planted}-b7ad6b7169203331-01`,
        b3: `${planted}-b7ad6b7169203331-1`,
        "X-B3-TraceId": planted,
        "X-B3-SpanId": "b7ad6b7169203331",
        baggage: "tenant=client-b",
      },
      data: { text: FIXTURE.benign, textType: "GROUP_NAME", policyProfile: "default" },
    });
    expect(res.status()).toBe(200);
    const { decisionId } = await res.json();

    const line = appLog().map(parse).find((l) => l?.message?.startsWith(`Decision ${decisionId}:`));
    expect(line?.traceId).toMatch(/^[0-9a-f]{32}$/);
    expect(line?.traceId).not.toBe(planted);
  });
});
