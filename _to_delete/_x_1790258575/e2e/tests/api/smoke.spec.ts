import { test, expect } from "../fixtures";

// @smoke: the only spec expected to pass before the skeleton tasks land.
test.describe("smoke @smoke", () => {
  test("liveness and readiness are UP", async ({ request }) => {
    const live = await request.get("/actuator/health/liveness");
    expect(live.status()).toBe(200);
    const ready = await request.get("/actuator/health/readiness");
    expect(ready.status()).toBe(200);
    expect((await ready.json()).status).toBe("UP");
  });

  test("info exposes the snapshot versions (T-011)", async ({ request }) => {
    test.fixme(true, "T-011: /actuator/info carries lexicon, model and policy versions");
    const res = await request.get("/actuator/info");
    const body = await res.json();
    expect(body.screenwise.versions.lexicon).toBeGreaterThan(0);
  });
});
