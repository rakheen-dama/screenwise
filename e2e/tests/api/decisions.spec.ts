import { test, expect, sql, uuid, onProfTestDb, FIXTURE, CLIENTS, CATEGORIES, SEVERITIES } from "../fixtures";

// T-035: a decision's current state, the taxonomy, and appeals.
const asA = { Authorization: `Bearer ${CLIENTS.a.token}` };
const asB = { Authorization: `Bearer ${CLIENTS.b.token}` };

test.describe("GET /v1/taxonomy", () => {
  test("lists the taxonomy with an ETag, and answers 304 to a client whose copy is current", async ({ request }) => {
    const res = await request.get("/v1/taxonomy", { headers: asA });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body.categories).toEqual([...CATEGORIES]);
    expect(body.severities).toEqual([...SEVERITIES]);
    expect(body.targetGroups).toContain("NATIONALITY");
    const etag = res.headers()["etag"];
    expect(etag).toMatch(/^"[0-9a-f]{32}"$/);
    // no-cache, not the API's usual no-store: the client may keep the body and revalidate it.
    expect(res.headers()["cache-control"]).toBe("no-cache");

    const current = await request.get("/v1/taxonomy", { headers: { ...asA, "If-None-Match": etag } });
    expect(current.status()).toBe(304);
    expect(current.headers()["etag"]).toBe(etag);
    expect(await current.text()).toBe("");

    const stale = await request.get("/v1/taxonomy", { headers: { ...asA, "If-None-Match": '"stale"' } });
    expect(stale.status()).toBe(200);
    // The same content has the same tag for every client.
    expect((await request.get("/v1/taxonomy", { headers: asB })).headers()["etag"]).toBe(etag);
  });

  test("needs a bearer token like every /v1 call", async ({ request }) => {
    expect((await request.get("/v1/taxonomy")).status()).toBe(401);
  });
});

test.describe("GET /v1/decisions/{id} current state", () => {
  test("after deep review escalates, the decision awaits a human", async ({ request, screenText }) => {
    const r = await screenText(FIXTURE.unknown);
    expect(r.verdict).toBe("REVIEW");
    const deep = await request.post(`/v1/decisions/${r.decisionId}/deep-review`, { headers: asA });
    expect((await deep.json()).verdict).toBe("ESCALATED");

    const current = await (await request.get(`/v1/decisions/${r.decisionId}`, { headers: asA })).json();
    expect(current.verdict).toBe("ESCALATED");
    expect(current.recommendedAction).toBe("HUMAN_REVIEW");
    expect(current.rationale).toBeTruthy();
    expect(current.outcome.stage).toBe("DEEP_REVIEW");
    // The evidence is still the first call's.
    expect(current.reasonCodes).toEqual(r.reasonCodes);
  });
});

test.describe("POST /v1/decisions/{id}/appeal", () => {
  test("queues the decision once for its own client; a repeat answers with the same item", async ({
    request,
    screenText,
  }) => {
    const r = await screenText(FIXTURE.highTerm);
    expect(r.verdict).toBe("BLOCK");
    const id = uuid(r.decisionId);

    const first = await request.post(`/v1/decisions/${id}/appeal`, {
      headers: asA,
      data: { reason: "zzappeal our club is named after a river" },
    });
    expect(first.status()).toBe(202);
    const appeal = await first.json();
    expect(appeal).toEqual({ appealId: expect.any(String), decisionId: id, status: "OPEN" });
    // The reason is screened text: never echoed.
    expect(JSON.stringify(appeal)).not.toContain("zzappeal");

    const second = await request.post(`/v1/decisions/${id}/appeal`, { headers: asA, data: { reason: "again" } });
    expect(second.status()).toBe(202);
    expect(await second.json()).toEqual(appeal);

    await onProfTestDb(() => {
      expect(
        sql(
          `select count(*) || '/' || min(status) || '/' || min(client_id) || '/' || min(id::text)
           from review_queue_item where decision_id = '${id}' and reason = 'APPEAL'`,
        ),
      ).toBe(`1/OPEN/${CLIENTS.a.id}/${uuid(appeal.appealId)}`);
      // The first reason is kept; the repeat stored nothing.
      expect(sql(`select appeal_reason from review_queue_item where id = '${uuid(appeal.appealId)}'`)).toBe(
        "zzappeal our club is named after a river",
      );
    });
  });

  test("an appeal without a body is accepted", async ({ request, screenText }) => {
    const r = await screenText(FIXTURE.benign);
    const res = await request.post(`/v1/decisions/${r.decisionId}/appeal`, { headers: asA });
    expect(res.status()).toBe(202);
    await onProfTestDb(() => {
      expect(
        sql(`select coalesce(appeal_reason, '<none>') from review_queue_item where decision_id = '${uuid(r.decisionId)}'`),
      ).toBe("<none>");
    });
  });

  test("client B appealing client A's decision is 404 and queues nothing", async ({ request, screenText }) => {
    const r = await screenText(FIXTURE.highTerm);
    const res = await request.post(`/v1/decisions/${r.decisionId}/appeal`, { headers: asB, data: { reason: "mine" } });
    expect(res.status()).toBe(404);
    expect(res.headers()["content-type"]).toContain("application/problem+json");
    await onProfTestDb(() => {
      expect(sql(`select count(*) from review_queue_item where decision_id = '${uuid(r.decisionId)}'`)).toBe("0");
    });
  });

  test("an overlong reason is 400 without echoing it, and a token without the appeal scope is 403", async ({
    request,
    screenText,
  }) => {
    const r = await screenText(FIXTURE.highTerm);
    const long = await request.post(`/v1/decisions/${r.decisionId}/appeal`, {
      headers: asA,
      data: { reason: "zzbadword ".repeat(60) },
    });
    expect(long.status()).toBe(400);
    const problem = await long.json();
    expect(problem.detail).toBe("reason must be at most 500 code points.");
    expect(JSON.stringify(problem)).not.toContain("zzbadword");

    const ops = await request.post(`/v1/decisions/${r.decisionId}/appeal`, {
      headers: { Authorization: `Bearer ${CLIENTS.ops.token}` },
    });
    expect(ops.status()).toBe(403);
  });
});
