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

/** GET /v1/decisions/{id} as client A reports a reviewer's verdict as final. */
async function expectHumanOutcome(
  request: import("@playwright/test").APIRequestContext,
  decisionId: string,
  verdict: "ALLOW" | "BLOCK",
) {
  const res = await request.get(`/v1/decisions/${decisionId}`, {
    headers: { Authorization: `Bearer ${CLIENTS.a.token}` },
  });
  expect(res.status()).toBe(200);
  const current = await res.json();
  expect(current.verdict).toBe(verdict);
  expect(current.recommendedAction).toBe("NONE");
  expect(current.outcome.stage).toBe("HUMAN_REVIEW");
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

    // The client polling the decision now sees the human outcome, with nothing left to do (T-035).
    await expectHumanOutcome(request, decisionId, "ALLOW");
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
    await expectHumanOutcome(request, decisionId, "BLOCK");
  });

  test("an appeal joins the queue with its reason, and the reviewer's verdict overturns the first call", async ({
    page,
    request,
  }) => {
    const blocked = await (await screen(request, FIXTURE.highTerm)).json();
    expect(blocked.verdict).toBe("BLOCK");
    const appeal = await request.post(`/v1/decisions/${blocked.decisionId}/appeal`, {
      headers: { Authorization: `Bearer ${CLIENTS.a.token}` },
      data: { reason: "zzappeal a surname, not a word" },
    });
    expect(appeal.status()).toBe(202);

    await login(page, "reviewer");
    await page.goto("/admin/queue");
    const row = page.getByTestId(`queue-item-${blocked.decisionId}`);
    await expect(row.getByTestId("queue-reason")).toHaveText("APPEAL");
    await expect(row.getByTestId("appeal-reason")).toHaveText("zzappeal a surname, not a word");
    await row.getByRole("button", { name: "Allow" }).click();
    await expect(row).toBeHidden();

    await expectHumanOutcome(request, blocked.decisionId, "ALLOW");
    await onProfTestDb(() => {
      expect(
        sql(`select status from review_queue_item where decision_id = '${uuid(blocked.decisionId)}' and reason = 'APPEAL'`),
      ).toBe("DONE");
    });
  });

  /** Fills the add form and returns the new draft's id from the confirmation. */
  async function draft(page: Page, term: string): Promise<string> {
    await page.goto("/admin/lexicon/new");
    await page.getByLabel("Term").fill(term);
    await page.getByLabel("Category").selectOption("PROFANITY");
    await page.getByLabel("Severity").selectOption("HIGH");
    await page.getByLabel("Languages").fill("en");
    await page.getByRole("button", { name: "Save as draft" }).click();
    const added = page.getByTestId("lexicon-added");
    await expect(added).toBeVisible();
    const id = (await added.locator("span").first().textContent())?.trim() ?? "";
    expect(id).toMatch(/^LEX-en-\d+$/);
    await expect(page.getByTestId(`lexicon-entry-${id}`).getByTestId("lexicon-status")).toHaveText("DRAFT");
    return id;
  }

  /** A signed-in POST that carries the CSRF token, so a 403 can only come from the route rule. */
  async function postWithCsrf(page: Page, path: string) {
    const token = await page.locator("meta[name=_csrf]").getAttribute("content");
    const header = await page.locator("meta[name=_csrf_header]").getAttribute("content");
    return page.request.post(path, { headers: { [header!]: token! }, maxRedirects: 0 });
  }

  test("editor drafts a term the API still allows; an approver activates it and the API blocks it under a higher lexicon version, no restart", async ({ page, request }) => {
    const before = await (await screen(request, "zznewterm gathering")).json();
    expect(before.verdict).not.toBe("BLOCK");

    await login(page, "editor");
    const id = await draft(page, "zznewterm");

    // A draft changes nothing: same version, same verdict.
    const drafted = await (await screen(request, "zznewterm gathering")).json();
    expect(drafted.verdict).not.toBe("BLOCK");
    expect(drafted.versions.lexicon).toBe(before.versions.lexicon);
    // The editor cannot reach the approver's page or its actions, token or not.
    await page.goto("/admin/lexicon");
    const activateAsEditor = await postWithCsrf(page, `/admin/lexicon/drafts/${id}/activate`);
    expect(activateAsEditor.status()).toBe(403);
    const draftsAsEditor = await page.goto("/admin/lexicon/drafts");
    expect(draftsAsEditor?.status()).toBe(403);

    await login(page, "approver");
    await page.goto("/admin/lexicon/drafts");
    const row = page.getByTestId(`draft-${id}`);
    await expect(row.getByTestId("draft-creator")).toHaveText("editor");
    await row.getByRole("button", { name: "Activate" }).click();
    await expect(page.getByTestId("draft-activated")).toBeVisible();
    await expect(page.getByTestId(`draft-${id}`)).toHaveCount(0);

    await expect
      .poll(async () => (await (await screen(request, "zznewterm gathering")).json()).verdict, { timeout: 10_000 })
      .toBe("BLOCK");
    const after = await (await screen(request, "zznewterm gathering")).json();
    expect(after.versions.lexicon).toBeGreaterThan(before.versions.lexicon);

    await onProfTestDb(() => {
      expect(sql(`select status || '/' || created_by from lexicon_entry where id = '${id}'`)).toBe("ACTIVE/editor");
      expect(sql(`select created_by || '/' || approved_by from lexicon_version where version = ${after.versions.lexicon}`)).toBe(
        "editor/approver",
      );
      expect(sql(`select string_agg(actor || ':' || action, ',' order by id) from audit_log where entity = 'lexicon_entry:${id}'`)).toBe(
        "editor:lexicon.create,approver:lexicon.activate",
      );
    });
  });

  test("the editor cannot add a universal term: those come from data/lexicon/all.csv (T-048)", async ({ page }) => {
    await login(page, "editor");
    await page.goto("/admin/lexicon/new");
    await page.getByLabel("Term").fill("zzconsoleuniversal");
    await page.getByLabel("Category").selectOption("PROFANITY");
    await page.getByLabel("Severity").selectOption("HIGH");
    await page.getByLabel("Languages").fill("all");
    await page.getByRole("button", { name: "Save as draft" }).click();
    await expect(page.getByTestId("form-error")).toHaveText(
      "Terms blocked in every language are added through data/lexicon/all.csv, not the console.",
    );
    await expect(page.getByTestId("lexicon-added")).toHaveCount(0);
    await onProfTestDb(() => {
      expect(sql(`select count(*) from lexicon_entry where id like 'LEX-all-%' and created_by = 'editor'`)).toBe("0");
    });
  });

  test("an approver is refused their own draft, and a rejected draft is retired without a version", async ({ page, request }) => {
    const before = await (await screen(request, FIXTURE.benign)).json();
    await login(page, "approver");
    const id = await draft(page, "zzowndraft");

    await page.goto("/admin/lexicon/drafts");
    await page.getByTestId(`draft-${id}`).getByRole("button", { name: "Activate" }).click();
    await expect(page.getByTestId("drafts-error")).toHaveText("A draft must be activated by someone other than the person who added it.");
    await expect(page.getByTestId(`draft-${id}`)).toBeVisible();
    await onProfTestDb(() => {
      expect(sql(`select status from lexicon_entry where id = '${id}'`)).toBe("DRAFT");
    });

    // Rejecting is not activation, so the creator may do it.
    await page.getByTestId(`draft-${id}`).getByRole("button", { name: "Reject" }).click();
    await expect(page.getByTestId("draft-rejected")).toBeVisible();
    await expect(page.getByTestId(`draft-${id}`)).toHaveCount(0);
    const after = await (await screen(request, FIXTURE.benign)).json();
    expect(after.versions.lexicon).toBe(before.versions.lexicon);
    await onProfTestDb(() => {
      expect(sql(`select status from lexicon_entry where id = '${id}'`)).toBe("RETIRED");
      expect(sql(`select string_agg(actor || ':' || action, ',' order by id) from audit_log where entity = 'lexicon_entry:${id}'`)).toBe(
        "approver:lexicon.create,approver:lexicon.reject",
      );
    });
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

    await login(page, "approver");
    // The id need not exist: without the token the answer is 403 from CSRF; with it, it would be 409.
    for (const action of ["activate", "reject"]) {
      const res = await page.request.post(`/admin/lexicon/drafts/LEX-zz-0001/${action}`, { maxRedirects: 0 });
      expect(res.status(), action).toBe(403);
    }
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
