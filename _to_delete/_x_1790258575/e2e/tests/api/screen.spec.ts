import { test, expect, screen, FIXTURE, CLIENTS } from "../fixtures";

// Written for T-012; each test is un-fixmed by the task that makes it pass.
test.describe("POST /v1/screen", () => {
  test.beforeEach(() => test.fixme(true, "T-012: screen endpoint skeleton"));

  test("known-benign name is allowed with high confidence", async ({ screenText }) => {
    const r = await screenText(FIXTURE.benign);
    expect(r.verdict).toBe("ALLOW");
    expect(r.reasonCodes).toEqual([]);
    expect(r.versions.lexicon).toBeGreaterThan(0);
  });

  test("HIGH lexicon term is blocked", async ({ screenText }) => {
    const r = await screenText(FIXTURE.highTerm);
    expect(r.verdict).toBe("BLOCK");
    expect(r.reasonCodes).toContain("LEXICON_HIGH");
  });

  test("obfuscated HIGH term is blocked (T-020 multi-candidate normalisation)", async ({ screenText }) => {
    test.fixme(true, "T-020");
    const r = await screenText(FIXTURE.highTermObfuscated);
    expect(r.verdict).toBe("BLOCK");
  });

  test("restricted name with qualifier is blocked deterministically", async ({ screenText }) => {
    test.fixme(true, "T-023: qualifier rules");
    const r = await screenText(FIXTURE.restricted);
    expect(r.verdict).toBe("BLOCK");
    expect(r.reasonCodes).toContain("RESTRICTED_NAME");
    expect(r.confidence).toBe(1);
  });

  test("unknown tokens go to REVIEW under the uncertainty rule", async ({ screenText }) => {
    const r = await screenText(FIXTURE.unknown);
    expect(r.verdict).toBe("REVIEW");
    expect(r.recommendedAction).toBe("DEEP_REVIEW");
  });

  test("response never echoes the input or matched terms", async ({ request }) => {
    const res = await screen(request, FIXTURE.highTerm);
    const body = await res.text();
    expect(body.toLowerCase()).not.toContain("zzbadword");
    expect(body).not.toContain("LEX-");
  });

  test("validation: empty text and over-long text are 400 problem details", async ({ request }) => {
    const empty = await screen(request, "");
    expect(empty.status()).toBe(400);
    expect(empty.headers()["content-type"]).toContain("application/problem+json");
    const long = await screen(request, "a".repeat(101));
    expect(long.status()).toBe(400);
  });

  test("missing token is 401; client B cannot read client A's decision (T-036 makes it 404)", async ({ request, screenText }) => {
    const anon = await request.post("/v1/screen", { data: { text: FIXTURE.benign, textType: "GROUP_NAME" } });
    expect(anon.status()).toBe(401);
    const a = await screenText(FIXTURE.benign);
    const asB = await request.get(`/v1/decisions/${a.decisionId}`, {
      headers: { Authorization: `Bearer ${CLIENTS.b.token}` },
    });
    expect([403, 404]).toContain(asB.status());
  });
});

test.describe("deep review", () => {
  test("REVIEW decision escalates through the fake provider and lands in the queue", async ({ request, screenText }) => {
    test.fixme(true, "T-012: deep-review endpoint with FakeDeepReviewProvider");
    const r = await screenText(FIXTURE.unknown);
    const res = await request.post(`/v1/decisions/${r.decisionId}/deep-review?mode=sync`, {
      headers: { Authorization: `Bearer ${CLIENTS.a.token}` },
    });
    expect(res.ok()).toBeTruthy();
    expect((await res.json()).verdict).toBe("ESCALATED");
  });
});
