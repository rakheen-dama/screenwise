import { test, expect } from "../fixtures";

// @smoke: the only spec expected to pass before the skeleton tasks land.
test.describe("smoke @smoke", () => {
  test("liveness and readiness are UP", async ({ request }) => {
    const live = await request.get("/actuator/health/liveness");
    expect(live.status()).toBe(200);
    const ready = await request.get("/actuator/health/readiness");
    expect(ready.status()).toBe(200);
    const readiness = await ready.json();
    expect(readiness.status).toBe("UP");
    // T-006: readiness includes the Postgres extension check (details shown in the e2e profile).
    expect(readiness.components["db-extensions"].status).toBe("UP");
    expect(readiness.components["db-extensions"].details.extensions).toEqual(["pg_trgm", "vector"]);
  });

  test("info exposes the snapshot versions (T-011)", async ({ request }) => {
    test.fixme(true, "T-011: /actuator/info carries lexicon, model and policy versions");
    const res = await request.get("/actuator/info");
    const body = await res.json();
    expect(body.screenwise.versions.lexicon).toBeGreaterThan(0);
  });
});
