import { test, expect, CONSOLE_USERS, FIXTURE, screen, CLIENTS, sql, uuid, onProfTestDb } from "../fixtures";
import type { Page } from "@playwright/test";

// The one flow that proves the feedback loop closes, plus the console's access and CSRF rules.
async function login(page: Page, user: keyof typeof CONSOLE_USERS) {
  await page.goto("/admin/login");
  await page.getByLabel("Username").fill(CONSOLE_USERS[user].username);
  await page.getByLabel("Password").fill(CONSOLE_USERS[user].password);
  await page.getByRole("button", { name: "Sign in" }).click();
  await expect(page).toHaveURL(/\/admin(\/|$)/);
}

/** Screens unknown tokens as client A and escalates them, so a queue item exists. */
async function escalated(request: import("@playwright/test").APIRequestContext): Promise<string> {
  const r = await (await screen(request, FIXTURE.unknown)).json();
  const res = await request.post(`/v1/decisions/${r.decisionId}/deep-review?mode=sync`, {
    headers: { Authorization: `Bearer ${CLIENTS.a.token}` },
  });
  expect((await res.json()).verdict).toBe("ESCALATED");
  return r.decisionId;
}

test.describe("admin console", () => {
  test("reviewer clears an escalated item", async ({ page, request }) => {
    const decisionId = await escalated(request);
    await login(page, "reviewer");
    await page.goto("/admin/queue");
    const row = page.getByTestId(`queue-item-${decisionId}`);
    await expect(row).toBeVisible();
    await row.getByRole("button", { name: "Allow" }).click();
    await expect(row).toBeHidden();
    // Stays gone after the page reloads: the item is resolved, not just removed from the DOM.
    await page.reload();
    await expect(page.getByTestId(`queue-item-${decisionId}`)).toHaveCount(0);

    await onProfTestDb(() => {
      const id = uuid(decisionId);
      expect(sql(`select verdict || '/' || reviewer_id || '/' || client_id from human_review where decision_id = '${id}'`)).toBe(
        `ALLOW/reviewer/${CLIENTS.a.id}`,
      );
      expect(
        sql(`select e.final_verdict from exemplar e join human_review h on h.id = e.source_review_id where h.decision_id = '${id}'`),
      ).toBe("ALLOW");
      expect(sql(`select count(*) from audit_log where action = 'queue.resolve' and after ->> 'decisionId' = '${id}'`)).toBe("1");
    });
  });

  test("reviewer blocks an escalated item", async ({ page, request }) => {
    const decisionId = await escalated(request);
    await login(page, "reviewer");
    await page.goto("/admin/queue");
    const row = page.getByTestId(`queue-item-${decisionId}`);
    await row.getByRole("button", { name: "Block" }).click();
    await expect(row).toBeHidden();
    await onProfTestDb(() => {
      expect(sql(`select verdict from human_review where decision_id = '${uuid(decisionId)}'`)).toBe("BLOCK");
    });
  });

  test("editor adds a term and the API blocks it with a higher lexicon version, no restart", async ({ page, request }) => {
    const before = await (await screen(request, "zznewterm gathering")).json();
    expect(before.verdict).not.toBe("BLOCK");

    await login(page, "editor");
    await page.goto("/admin/lexicon/new");
    await page.getByLabel("Term").fill("zznewterm");
    await page.getByLabel("Category").selectOption("PROFANITY");
    await page.getByLabel("Severity").selectOption("HIGH");
    await page.getByLabel("Languages").fill("en");
    await page.getByRole("button", { name: "Save and activate" }).click();
    await expect(page.getByText("Lexicon version")).toBeVisible();

    await expect
      .poll(async () => (await (await screen(request, "zznewterm gathering")).json()).verdict, { timeout: 10_000 })
      .toBe("BLOCK");
    const after = await (await screen(request, "zznewterm gathering")).json();
    expect(after.versions.lexicon).toBeGreaterThan(before.versions.lexicon);
  });

  test("reviewer cannot open the lexicon editor", async ({ page }) => {
    await login(page, "reviewer");
    const res = await page.goto("/admin/lexicon/new");
    expect(res?.status()).toBe(403);
  });

  test("editor cannot open the review queue", async ({ page }) => {
    await login(page, "editor");
    const res = await page.goto("/admin/queue");
    expect(res?.status()).toBe(403);
  });

  test("anonymous visitors are sent to the login page, and a wrong password stays there", async ({ page }) => {
    for (const path of ["/admin", "/admin/queue", "/admin/lexicon/new", "/somewhere-else"]) {
      await page.goto(path);
      await expect(page).toHaveURL(/\/admin\/login$/);
    }
    await page.getByLabel("Username").fill(CONSOLE_USERS.reviewer.username);
    await page.getByLabel("Password").fill("not-the-password");
    await page.getByRole("button", { name: "Sign in" }).click();
    await expect(page.getByTestId("login-error")).toBeVisible();
  });

  test("console pages carry a strict Content-Security-Policy and htmx runs without eval", async ({ page }) => {
    const res = await page.goto("/admin/login");
    const csp = res?.headers()["content-security-policy"] ?? "";
    expect(csp).toContain("script-src 'self'");
    expect(csp).toContain("frame-ancestors 'none'");
    expect(csp).not.toContain("unsafe-inline");
    await login(page, "reviewer");
    await page.goto("/admin/queue");
    expect(await page.evaluate(() => (window as unknown as { htmx: { config: { allowEval: boolean } } }).htmx.config.allowEval)).toBe(false);
  });

  test("severe text is blurred until clicked", async ({ page }) => {
    await login(page, "editor");
    await page.goto("/admin/lexicon");
    // LEX-zz-0002 is the synthetic SEVERE example seeded from data/examples.
    const term = page.getByTestId("lexicon-entry-LEX-zz-0002").getByTestId("lexicon-term");
    await expect(term).toHaveCSS("filter", /blur/);
    await term.click();
    await expect(term).toHaveCSS("filter", "none");
  });
});

test.describe("admin console CSRF", () => {
  // Logged in first: an anonymous POST is refused whether or not CSRF is on, which would prove nothing.
  test("every state-changing POST without a CSRF token is 403 and changes nothing", async ({ page, request }) => {
    const decisionId = await escalated(request);
    await login(page, "reviewer");
    await page.goto("/admin/queue");
    const allow = page.getByTestId(`queue-item-${decisionId}`).getByRole("button", { name: "Allow" });
    const allowPath = await allow.getAttribute("hx-post");
    expect(allowPath).toMatch(/^\/admin\/queue\/[0-9a-f-]{36}\/allow$/);

    for (const path of [allowPath!, allowPath!.replace(/allow$/, "block"), "/admin/logout"]) {
      const res = await page.request.post(path, { maxRedirects: 0 });
      expect(res.status(), path).toBe(403);
    }
    // Still open and still signed in: neither the verdict nor the logout happened.
    await page.reload();
    await expect(page.getByTestId(`queue-item-${decisionId}`)).toBeVisible();

    await login(page, "editor");
    const add = await page.request.post("/admin/lexicon", {
      form: { term: "zzcsrfterm", category: "PROFANITY", severity: "HIGH", languages: "en" },
      maxRedirects: 0,
    });
    expect(add.status()).toBe(403);
    await page.goto("/admin/lexicon");
    await expect(page.getByText("zzcsrfterm")).toHaveCount(0);
  });

  test("the login form itself needs its CSRF token", async ({ page }) => {
    await page.goto("/admin/login");
    const res = await page.request.post("/admin/login", {
      form: { username: CONSOLE_USERS.reviewer.username, password: CONSOLE_USERS.reviewer.password },
      maxRedirects: 0,
    });
    expect(res.status()).toBe(403);
  });
});
