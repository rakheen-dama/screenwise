import { test, expect, CONSOLE_USERS, FIXTURE, screen, CLIENTS } from "../fixtures";
import type { Page } from "@playwright/test";

// Written for T-013. The one flow that proves the feedback loop closes.
async function login(page: Page, user: keyof typeof CONSOLE_USERS) {
  await page.goto("/admin/login");
  await page.getByLabel("Username").fill(CONSOLE_USERS[user].username);
  await page.getByLabel("Password").fill(CONSOLE_USERS[user].password);
  await page.getByRole("button", { name: "Sign in" }).click();
  await expect(page).toHaveURL(/\/admin(\/|$)/);
}

test.describe("admin console", () => {
  test.beforeEach(() => test.fixme(true, "T-013: console skeleton"));

  test("reviewer clears an escalated item", async ({ page, request }) => {
    const r = await (await screen(request, FIXTURE.unknown)).json();
    await request.post(`/v1/decisions/${r.decisionId}/deep-review?mode=sync`, {
      headers: { Authorization: `Bearer ${CLIENTS.a.token}` },
    });
    await login(page, "reviewer");
    await page.goto("/admin/queue");
    const row = page.getByTestId(`queue-item-${r.decisionId}`);
    await expect(row).toBeVisible();
    await row.getByRole("button", { name: "Allow" }).click();
    await expect(row).toBeHidden();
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
      .poll(async () => (await (await screen(request, "zznewterm gathering")).json()).verdict, { timeout: 15_000 })
      .toBe("BLOCK");
    const after = await (await screen(request, "zznewterm gathering")).json();
    expect(after.versions.lexicon).toBeGreaterThan(before.versions.lexicon);
  });

  test("reviewer cannot open the lexicon editor", async ({ page }) => {
    await login(page, "reviewer");
    const res = await page.goto("/admin/lexicon/new");
    expect(res?.status()).toBe(403);
  });
});
