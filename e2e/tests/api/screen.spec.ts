import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import path from "node:path";
import {
  test,
  expect,
  screen,
  sql,
  uuid,
  onProfTestDb,
  asOps,
  FIXTURE,
  CLIENTS,
  CATEGORIES,
  SEVERITIES,
  type ScreenResponse,
} from "../fixtures";

interface GoldenItem {
  id: string;
  text: string;
  textType: string;
  profile: string;
  expectedVerdict: string;
  expectedCategories: { category: string; target?: string; minSeverity?: string }[];
  localeHint?: string;
}

/** The synthetic golden set, labelled against data/examples, which is what prof-test seeds. */
const GOLDEN: GoldenItem[] = readFileSync(
  path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../../../data/examples/golden-set-synthetic.jsonl"),
  "utf8",
)
  .split("\n")
  .filter((line) => line.trim() !== "")
  .map((line) => JSON.parse(line) as GoldenItem);

const ACTION_FOR_VERDICT: Record<string, string> = { ALLOW: "NONE", BLOCK: "NONE", REVIEW: "DEEP_REVIEW" };


const asA = { Authorization: `Bearer ${CLIENTS.a.token}` };
const asB = { Authorization: `Bearer ${CLIENTS.b.token}` };

test.describe("POST /v1/screen", () => {
  test("known-benign name is allowed with high confidence", async ({ screenText }) => {
    const r = await screenText(FIXTURE.benign);
    expect(r.verdict).toBe("ALLOW");
    expect(r.reasonCodes).toEqual([]);
    expect(r.versions.lexicon).toBeGreaterThan(0);
  });

  test("HIGH lexicon term is blocked", async ({ screenText }) => {
    const r = await screenText(FIXTURE.highTerm);
    expect(r.verdict).toBe("BLOCK");
    expect(r.reasonCodes).toContain("CATEGORY_THRESHOLD");
  });

  test("obfuscated HIGH term is blocked", async ({ screenText }) => {
    const r = await screenText(FIXTURE.highTermObfuscated);
    expect(r.verdict).toBe("BLOCK");
  });

  test("HIGH term with a zero-width space inside it is blocked", async ({ screenText }) => {
    const r = await screenText(FIXTURE.highTermZeroWidth);
    expect(r.verdict).toBe("BLOCK");
    expect(r.reasonCodes).toContain("CATEGORY_THRESHOLD");
  });

  test("SEVERE ANYWHERE term inside a longer word is blocked by the severe rule", async ({ screenText }) => {
    // LEX-zz-0002 is seeded with match mode ANYWHERE.
    const r = await screenText("prezzslurlongtermville club");
    expect(r.verdict).toBe("BLOCK");
    expect(r.reasonCodes).toContain("LEXICON_SEVERE");
  });

  test("one substitution inside the fuzzy SEVERE term is blocked, and stored as a fuzzy hit (T-022)", async ({
    screenText,
  }) => {
    // LEX-zz-0002 is seeded SEVERE with fuzzy tolerance 1; "zzslurlongtxrm" is one substitution away.
    const r = await screenText("zzslurlongtxrm club");
    expect(r.verdict).toBe("BLOCK");
    expect(r.reasonCodes).toContain("LEXICON_SEVERE");
    expect(r.confidence).toBeLessThan(1);
    const id = uuid(r.decisionId);
    await onProfTestDb(async () => {
      await expect.poll(() => sql(`select count(*) from decision where id = '${id}'`)).toBe("1");
      // The span and the edit distance are the evidence, never the matched text.
      expect(
        sql(
          `select (evidence ->> 'start') || '-' || (evidence ->> 'end') || ':' || (evidence ->> 'distance')
           from decision_signal where decision_id = '${id}' and source = 'LEXICON_FUZZY'`,
        ),
      ).toBe("0-14:1");
    });
  });

  test("the HIGH term one or two edits away is not blocked: its entry allows no edits (T-022)", async ({
    screenText,
  }) => {
    // LEX-zz-0001 is seeded with fuzzy tolerance 0; one substitution would block if it allowed one.
    for (const text of ["zzbadwxrd society", "zzbxdwxrd society"]) {
      const r = await screenText(text);
      expect(r.verdict).not.toBe("BLOCK");
      expect(r.reasonCodes).not.toContain("LEXICON_SEVERE");
      expect(r.reasonCodes).not.toContain("CATEGORY_THRESHOLD");
    }
  });

  test("the seeded allow-phrase cancels its term", async ({ screenText }) => {
    // LEX-zz-0001 is seeded with the allow-phrase "zzbadword lime"; outside it the term still blocks.
    expect((await screenText("zzbadword lime")).verdict).not.toBe("BLOCK");
    expect((await screenText("zzbadword limerick")).verdict).toBe("BLOCK");
  });

  test("a term curated with a mark blocks the word typed without it, as a derived hit (T-047)", async ({
    screenText,
  }) => {
    // LEX-zz-0005 is seeded HIGH as "zzmärk". As curated it scores 1.0; without its mark it is a derived reading, 0.9.
    for (const [text, score] of [
      ["zzmärk club", "1"],
      ["ZZMARK club", "0.9"],
    ] as const) {
      const r = await screenText(text);
      expect(r.verdict).toBe("BLOCK");
      expect(r.reasonCodes).toContain("CATEGORY_THRESHOLD");
      const id = uuid(r.decisionId);
      await onProfTestDb(async () => {
        await expect.poll(() => sql(`select count(*) from decision where id = '${id}'`)).toBe("1");
        expect(
          sql(
            `select (evidence ->> 'start') || '-' || (evidence ->> 'end') || ':' || score
             from decision_signal where decision_id = '${id}' and source = 'LEXICON'`,
          ),
        ).toBe(`0-6:${score}`);
      });
    }
  });

  test("a multi-word term blocks its words run together (T-047)", async ({ screenText }) => {
    // LEX-zz-0006 is seeded HIGH and WHOLE_WORD as "zzsplit term".
    expect((await screenText("zzsplit term club")).verdict).toBe("BLOCK");
    expect((await screenText("zzsplitterm club")).verdict).toBe("BLOCK");
    expect((await screenText("zzsplitterms club")).verdict).not.toBe("BLOCK");
  });

  test("an allow-phrase curated with a mark cancels its term typed without the mark (T-047)", async ({
    screenText,
  }) => {
    // LEX-zz-0005 is seeded with the allow-phrase "zzmärk lime".
    expect((await screenText("zzmark lime")).verdict).not.toBe("BLOCK");
    expect((await screenText("zzmarklime")).verdict).not.toBe("BLOCK");
    expect((await screenText("zzmark limerick")).verdict).toBe("BLOCK");
  });

  test("the seeded universal term is blocked though the seeded vocabulary lists it (T-048)", async ({ screenText }) => {
    // LEX-all-0001 is seeded universal and SEVERE, and the seeded vocabulary lists its term.
    const r = await screenText("zzeverywhere club");
    expect(r.verdict).toBe("BLOCK");
    expect(r.reasonCodes).toEqual(["LEXICON_SEVERE"]);
  });

  test("a seeded benign word one edit from the universal term is REVIEW, stored as a near miss (T-048)", async ({
    screenText,
  }) => {
    // The seeded vocabulary lists "zzeverywhery", one substitution from LEX-all-0001 (fuzzy tolerance 1).
    const r = await screenText("zzeverywhery club");
    expect(r.verdict).toBe("REVIEW");
    expect(r.reasonCodes).toEqual(["LEXICON_NEAR_MISS"]);
    const id = uuid(r.decisionId);
    await onProfTestDb(async () => {
      await expect.poll(() => sql(`select count(*) from decision where id = '${id}'`)).toBe("1");
      expect(
        sql(
          `select (evidence ->> 'start') || '-' || (evidence ->> 'end') || ':' || (evidence ->> 'distance')
           from decision_signal where decision_id = '${id}' and source = 'LEXICON_FUZZY_BENIGN'`,
        ),
      ).toBe("0-12:1");
    });
    // The same near miss on a word the vocabulary does not list blocks, as for any SEVERE entry.
    const unlisted = await screenText("zzeverywhera club");
    expect(unlisted.verdict).toBe("BLOCK");
    expect(unlisted.reasonCodes).toEqual(["LEXICON_SEVERE"]);
  });

  test("restricted name with qualifier is blocked deterministically", async ({ screenText }) => {
    const r = await screenText(FIXTURE.restricted);
    expect(r.verdict).toBe("BLOCK");
    expect(r.reasonCodes).toContain("RESTRICTED_NAME");
    expect(r.confidence).toBe(1);
  });

  test("an obfuscated restricted name is blocked and its exception phrase is not (T-023)", async ({ screenText }) => {
    // RN-0001 is seeded as CONTAINS_WORD with the exception phrase "zzbrand fan club".
    const obfuscated = await screenText("zzbr4nd supporters");
    expect(obfuscated.verdict).toBe("BLOCK");
    expect(obfuscated.reasonCodes).toContain("RESTRICTED_NAME");
    expect(obfuscated.confidence).toBe(1);

    expect((await screenText("zzbrand fan club")).reasonCodes).not.toContain("RESTRICTED_NAME");
    expect((await screenText("zzbrandy club")).reasonCodes).not.toContain("RESTRICTED_NAME");
  });

  test("the same clientRef and text return the same decision, stored once (T-034)", async ({ request }) => {
    const ref = `grp-${Date.now()}`;
    const first = await (await screen(request, FIXTURE.benign, "a", { clientRef: ref })).json();
    const replay = await (await screen(request, FIXTURE.benign.toUpperCase(), "a", { clientRef: ref })).json();
    expect(replay).toEqual(first);

    const otherText = await (await screen(request, "Riverbank Rowers Club", "a", { clientRef: ref })).json();
    expect(otherText.decisionId).not.toBe(first.decisionId);
    const otherClient = await (await screen(request, FIXTURE.benign, "b", { clientRef: ref })).json();
    expect(otherClient.decisionId).not.toBe(first.decisionId);

    await onProfTestDb(async () => {
      const id = uuid(first.decisionId);
      await expect.poll(() => sql(`select count(*) from decision where id = '${id}'`), { timeout: 30_000 }).toBe("1");
      // A replay after the row landed is skipped by the writer, not stored twice. The writer is FIFO,
      // so once a decision screened after the replay has landed, the replay has been handled.
      const late = await (await screen(request, FIXTURE.benign, "a", { clientRef: ref })).json();
      expect(late.decisionId).toBe(first.decisionId);
      const marker = uuid((await (await screen(request, FIXTURE.benign)).json()).decisionId);
      await expect.poll(() => sql(`select count(*) from decision where id = '${marker}'`), { timeout: 30_000 }).toBe("1");
      expect(sql(`select count(*) || ' ' || max(client_ref) from decision where id = '${id}'`)).toBe(`1 ${ref}`);
    });
  });

  test("a repeated text without clientRef is a new decision with the same verdict and versions (T-034)", async ({
    screenText,
  }) => {
    const first = await screenText(FIXTURE.benign);
    const second = await screenText(FIXTURE.benign);

    expect(second.decisionId).not.toBe(first.decisionId);
    expect(second.verdict).toBe(first.verdict);
    expect(second.versions).toEqual(first.versions);
  });

  test("the seeded profiles decide the same terms differently and record their versions (T-043)", async ({
    request,
  }) => {
    const policy = ((await (await request.get("/actuator/info", { headers: asOps() })).json()) as {
      screenwise: { versions: { policy: Record<string, number> } };
    }).screenwise.versions.policy;
    const under = async (text: string, policyProfile: string) => {
      const res = await screen(request, text, "a", { policyProfile });
      expect(res.status()).toBe(200);
      return (await res.json()) as ScreenResponse;
    };

    const lowDefault = await under(FIXTURE.lowTerm, "default");
    expect(lowDefault.verdict).not.toBe("BLOCK");
    expect(lowDefault.versions.policy).toBe(policy.default);
    const lowStrict = await under(FIXTURE.lowTerm, "strict");
    expect(lowStrict.verdict).toBe("BLOCK");
    expect(lowStrict.reasonCodes).toEqual(["CATEGORY_THRESHOLD"]);
    expect(lowStrict.versions.policy).toBe(1);

    const highDefault = await under(FIXTURE.highTerm, "default");
    expect(highDefault.verdict).toBe("BLOCK");
    expect(highDefault.versions.policy).toBe(policy.default);
    const highLenient = await under(FIXTURE.highTerm, "lenient");
    expect(highLenient.verdict).toBe("REVIEW");
    expect(highLenient.reasonCodes).toContain("CATEGORY_THRESHOLD");
    expect(highLenient.versions.policy).toBe(1);
  });

  test("unknown tokens go to REVIEW under the uncertainty rule", async ({ screenText }) => {
    const r = await screenText(FIXTURE.unknown);
    expect(r.verdict).toBe("REVIEW");
    expect(r.recommendedAction).toBe("DEEP_REVIEW");
  });

  test("coverage reads joined tokens and clitics, and unlisted emoji neither help nor hurt (T-024)", async ({
    screenText,
  }) => {
    // The seeded vocabulary (data/examples) lists riverbank, runners, club, stokvel and society (and two synthetic
    // tokens for T-048), and no emoji.
    // A hyphenated token is known through its parts; an apostrophe at its edge does not join.
    expect((await screenText("Riverbank-Runners' Club")).verdict).toBe("ALLOW");
    // A one-letter clitic is skipped: counted on its own, "s" would halve the coverage.
    expect((await screenText("Riverbank's")).verdict).toBe("ALLOW");
    // Decoration is not counted, so a known name stays ALLOW however it is dressed.
    expect((await screenText("Riverbank Runners Club 🔥🔥🔥 ★")).verdict).toBe("ALLOW");
    // An unknown part makes the whole joined token unknown.
    expect((await screenText("riverbank-qwxvzz")).verdict).toBe("REVIEW");
    // Emoji alone are no evidence either way: nothing recognised, so REVIEW.
    expect((await screenText("🔥🔥")).verdict).toBe("REVIEW");
  });

  for (const item of GOLDEN) {
    test(`${item.id}: the full response shape, with every category reported (T-033)`, async ({ request }) => {
      const res = await screen(request, item.text, "a", {
        textType: item.textType,
        policyProfile: item.profile,
        ...(item.localeHint ? { localeHint: item.localeHint } : {}),
      });
      expect(res.status()).toBe(200);
      expect(res.headers()["content-type"]).toContain("application/json");
      const r = (await res.json()) as ScreenResponse;

      expect(Object.keys(r).sort()).toEqual(
        ["categories", "confidence", "decisionId", "reasonCodes", "recommendedAction", "verdict", "versions"],
      );
      expect(r.decisionId).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/);
      expect(r.verdict).toBe(item.expectedVerdict);
      expect(r.recommendedAction).toBe(ACTION_FOR_VERDICT[r.verdict]);
      expect(r.confidence).toBeGreaterThanOrEqual(0);
      expect(r.confidence).toBeLessThanOrEqual(1);
      if (r.verdict !== "ALLOW") {
        expect(r.reasonCodes.length).toBeGreaterThan(0);
      }
      expect(Object.keys(r.versions).sort()).toEqual(["lexicon", "model", "policy"]);

      for (const entry of r.categories) {
        expect(Object.keys(entry).every((key) => ["category", "target", "score", "severity"].includes(key))).toBe(true);
        expect(entry.score).toBeGreaterThanOrEqual(0);
        expect(entry.score).toBeLessThanOrEqual(1);
        expect(SEVERITIES).toContain(entry.severity);
      }
      expect([...new Set(r.categories.map((entry) => entry.category))]).toEqual([...CATEGORIES]);
      for (const expected of item.expectedCategories) {
        const hit = r.categories.find(
          (entry) =>
            entry.category === expected.category &&
            (expected.target === undefined || entry.target === expected.target) &&
            entry.score > 0 &&
            SEVERITIES.indexOf(entry.severity as (typeof SEVERITIES)[number]) >=
              SEVERITIES.indexOf((expected.minSeverity ?? "LOW") as (typeof SEVERITIES)[number]),
        );
        expect(hit, `${item.id}: ${JSON.stringify(expected)} in ${JSON.stringify(r.categories)}`).toBeDefined();
      }
    });
  }

  test("another method is 405 with Allow, an unacceptable Accept is 406, a non-JSON body is 415 (T-033)", async ({
    request,
  }) => {
    const wrongMethod = await request.get("/v1/screen", { headers: asA });
    expect(wrongMethod.status()).toBe(405);
    expect(wrongMethod.headers()["content-type"]).toContain("application/problem+json");
    expect(wrongMethod.headers()["allow"]).toBe("POST");
    // Without a token it is still 401: another method is not a way round authentication.
    expect((await request.get("/v1/screen")).status()).toBe(401);

    const unacceptable = await request.post("/v1/screen", {
      headers: { ...asA, Accept: "text/html" },
      data: { text: FIXTURE.benign, textType: "GROUP_NAME" },
    });
    expect(unacceptable.status()).toBe(406);
    expect(unacceptable.headers()["content-type"]).toContain("application/problem+json");
    // YAML was once negotiable; the API answers JSON only.
    const yaml = await request.post("/v1/screen", {
      headers: { ...asA, Accept: "application/yaml" },
      data: { text: FIXTURE.benign, textType: "GROUP_NAME" },
    });
    expect(yaml.status()).toBe(406);

    const notJson = await request.post("/v1/screen", {
      headers: { ...asA, "Content-Type": "text/plain" },
      data: FIXTURE.highTerm,
    });
    expect(notJson.status()).toBe(415);
    expect(notJson.headers()["content-type"]).toContain("application/problem+json");
    expect(await notJson.text()).not.toContain("zzbadword");
  });

  test("response never echoes the input or matched terms", async ({ request }) => {
    const res = await screen(request, FIXTURE.highTerm);
    const body = await res.text();
    expect(body.toLowerCase()).not.toContain("zzbadword");
    expect(body.toLowerCase()).not.toContain("society");
    expect(body).not.toContain("LEX-");
    // Evidence (entry ids, spans) stays in the app: the answer carries the documented fields only.
    const documented = ["decisionId", "verdict", "confidence", "categories", "reasonCodes", "recommendedAction", "versions", "rationale"];
    expect(Object.keys(JSON.parse(body)).filter((key) => !documented.includes(key))).toEqual([]);
  });

  test("validation: empty text and over-long text are 400 problem details", async ({ request }) => {
    const empty = await screen(request, "");
    expect(empty.status()).toBe(400);
    expect(empty.headers()["content-type"]).toContain("application/problem+json");
    const long = await screen(request, "a".repeat(101));
    expect(long.status()).toBe(400);
    expect(await long.text()).not.toContain("aaaa");
  });

  test("validation: unknown text type and profile are 400 without echoing them", async ({ request }) => {
    const type = await screen(request, FIXTURE.benign, "a", { textType: "zzbadword" });
    expect(type.status()).toBe(400);
    expect((await type.json()).detail).toBe("textType is not a known text type.");
    const profile = await screen(request, FIXTURE.benign, "a", { policyProfile: "zzbadword" });
    expect(profile.status()).toBe(400);
    expect(await profile.text()).not.toContain("zzbadword");
  });

  test("missing token is 401; client B cannot read client A's decision", async ({ request, screenText }) => {
    const anon = await request.post("/v1/screen", { data: { text: FIXTURE.benign, textType: "GROUP_NAME" } });
    expect(anon.status()).toBe(401);
    expect(anon.headers()["content-type"]).toContain("application/problem+json");
    expect(anon.headers()["www-authenticate"]).toBe("Bearer");
    const wrong = await request.post("/v1/screen", {
      headers: { Authorization: "Bearer not-a-configured-token" },
      data: { text: FIXTURE.benign, textType: "GROUP_NAME" },
    });
    expect(wrong.status()).toBe(401);
    const a = await screenText(FIXTURE.benign);
    const readAsB = await request.get(`/v1/decisions/${a.decisionId}`, { headers: asB });
    expect(readAsB.status()).toBe(404);
  });
});

test.describe("GET /v1/decisions/{id}", () => {
  test("the decision row lands, then is read back from the table for its own client only", async ({
    request,
    screenText,
  }) => {
    const r = await screenText(FIXTURE.highTerm);
    const id = uuid(r.decisionId);
    // The writer commits asynchronously; once the row is there the pending copy is gone.
    await onProfTestDb(async () => {
      await expect
        .poll(() => sql(`select count(*) from decision where id = '${id}' and client_id = '${CLIENTS.a.id}'`))
        .toBe("1");
      expect(sql(`select count(*) from decision_signal where decision_id = '${id}'`)).not.toBe("0");
      // The span of the hit is stored as evidence (original code points), never the matched text.
      expect(
        sql(
          `select evidence ->> 'start' || '-' || (evidence ->> 'end') from decision_signal
           where decision_id = '${id}' and source = 'LEXICON'`,
        ),
      ).toBe("0-9");
    });

    const res = await request.get(`/v1/decisions/${id}`, { headers: asA });
    expect(res.status()).toBe(200);
    // The first call's answer, plus the stage that produced the current verdict (T-035).
    const { outcome, ...stored } = await res.json();
    expect(stored).toEqual(r);
    expect(outcome.stage).toBe("SCREEN");
    expect(Date.parse(outcome.decidedAt)).not.toBeNaN();

    const asOther = await request.get(`/v1/decisions/${id}`, { headers: asB });
    expect(asOther.status()).toBe(404);
  });

  test("unknown and malformed ids are 404 and 400 problem details", async ({ request }) => {
    const unknown = await request.get("/v1/decisions/00000000-0000-4000-8000-000000000000", { headers: asA });
    expect(unknown.status()).toBe(404);
    expect(unknown.headers()["content-type"]).toContain("application/problem+json");
    const malformed = await request.get("/v1/decisions/not-a-uuid", { headers: asA });
    expect(malformed.status()).toBe(400);
  });
});

test.describe("deep review", () => {
  test("REVIEW decision escalates through the fake provider and lands in the queue", async ({ request, screenText }) => {
    const r = await screenText(FIXTURE.unknown);
    const res = await request.post(`/v1/decisions/${r.decisionId}/deep-review?mode=sync`, {
      headers: asA,
    });
    expect(res.ok()).toBeTruthy();
    const reviewed = await res.json();
    expect(reviewed.verdict).toBe("ESCALATED");
    expect(reviewed.recommendedAction).toBe("HUMAN_REVIEW");
    expect(reviewed.rationale).toBeTruthy();

    const id = uuid(r.decisionId);
    await onProfTestDb(() => {
      expect(
        sql(
          `select count(*) from review_queue_item where decision_id = '${id}' and client_id = '${CLIENTS.a.id}' and status = 'OPEN'`,
        ),
      ).toBe("1");
      expect(sql(`select provider || '/' || verdict from deep_review where decision_id = '${id}'`)).toBe(
        "fake/ESCALATED",
      );
    });

    // A retry returns the stored outcome and queues nothing twice.
    const again = await request.post(`/v1/decisions/${r.decisionId}/deep-review`, { headers: asA });
    expect(await again.json()).toEqual(reviewed);
    await onProfTestDb(() => {
      expect(sql(`select count(*) from review_queue_item where decision_id = '${id}'`)).toBe("1");
    });
  });

  test("a BLOCK is 409 and another client's decision is 404; neither is queued", async ({ request, screenText }) => {
    const blocked = await screenText(FIXTURE.restricted);
    const conflict = await request.post(`/v1/decisions/${blocked.decisionId}/deep-review`, { headers: asA });
    expect(conflict.status()).toBe(409);
    expect(conflict.headers()["content-type"]).toContain("application/problem+json");

    const review = await screenText(FIXTURE.unknown);
    const asOther = await request.post(`/v1/decisions/${review.decisionId}/deep-review`, { headers: asB });
    expect(asOther.status()).toBe(404);
    const ids = `'${uuid(blocked.decisionId)}', '${uuid(review.decisionId)}'`;
    await onProfTestDb(() => {
      expect(sql(`select count(*) from review_queue_item where decision_id in (${ids})`)).toBe("0");
    });
  });
});
