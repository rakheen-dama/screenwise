import { defineConfig, devices } from "@playwright/test";

// The stack is started by scripts/e2e.sh (or point E2E_BASE_URL at any running system).
const baseURL = process.env.E2E_BASE_URL ?? "http://localhost:8081";

export default defineConfig({
  testDir: "./tests",
  // Keycloak tokens for the test clients, fetched once (T-046).
  globalSetup: "./tests/global-setup.ts",
  outputDir: "./output/test-results",
  fullyParallel: false, // the stack is one shared database; specs that mutate state are ordered
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 1 : 0,
  workers: 1,
  reporter: [["list"], ["html", { outputFolder: "./playwright-report", open: "never" }]],
  timeout: 30_000,
  expect: { timeout: 10_000 },
  use: {
    baseURL,
    trace: "retain-on-failure",
    screenshot: "only-on-failure",
    extraHTTPHeaders: { Accept: "application/json" },
  },
  projects: [
    { name: "api", testMatch: /tests\/api\/.*\.spec\.ts/ },
    { name: "console", testMatch: /tests\/console\/.*\.spec\.ts/, use: { ...devices["Desktop Chrome"] } },
  ],
});
