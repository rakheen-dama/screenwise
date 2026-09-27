import { randomUUID } from "node:crypto";
import { test, expect, sql, sqlWrite, uuid, hasProfTestDb, FIXTURE, CLIENTS } from "../fixtures";

// T-030: what the schema itself enforces. Every check needs the prof-test database.
test.describe("schema hardening", () => {
  test.skip(!hasProfTestDb, "needs the prof-test database");

  const asA = { Authorization: `Bearer ${CLIENTS.a.token}` };

  test("audit_log accepts inserts and rejects UPDATE, DELETE and TRUNCATE", () => {
    const id = sqlWrite(
      `insert into audit_log (actor, action, entity, after)
         values ('e2e', 'schema.check', 'audit_log:e2e', '{}') returning id`,
    );
    expect(id).toMatch(/^\d+$/);

    for (const statement of [
      `update audit_log set actor = 'someone else' where id = ${id}`,
      `delete from audit_log where id = ${id}`,
      `truncate audit_log`,
    ]) {
      expect(() => sqlWrite(statement), statement).toThrow(/audit_log is append-only/);
    }
    expect(sql(`select actor || '/' || action from audit_log where id = ${id}`)).toBe("e2e/schema.check");
  });

  test("a lexicon version approved by its own creator is rejected", () => {
    const before = sql(`select max(version) from lexicon_version`);
    expect(() =>
      sqlWrite(
        `insert into lexicon_version (version, created_by, approved_by, change_summary)
           select max(version) + 1, 'editor', 'editor', 'e2e two-person check' from lexicon_version`,
      ),
    ).toThrow(/lexicon_version_two_person/);
    expect(sql(`select max(version) from lexicon_version`)).toBe(before);
  });

  test("retention hashes original_text of an old decision, clears its clientRef, keeps normalised_text, and stops its deep review", async ({
    request,
    screenText,
  }) => {
    // The e2e profile keeps text for one day and runs the job every two seconds.
    const recent = uuid((await screenText(FIXTURE.benign)).decisionId);
    await expect.poll(() => sql(`select count(*) from decision where id = '${recent}'`)).toBe("1");

    const old = randomUUID();
    // Two days back may be last month, whose partition start-up did not create.
    sqlWrite(`select ensure_decision_partitions((now() - interval '2 days')::date)`);
    sqlWrite(
      `insert into decision (id, client_id, text_type, policy_profile, original_text, normalised_text, verdict,
                             confidence, reason_codes, lexicon_version, model_version, policy_version, created_at,
                             client_ref)
         values ('${old}', '${CLIENTS.a.id}', 'GROUP_NAME', 'default', '${FIXTURE.benign}', 'riverbank runners club',
                 'REVIEW', 0, '{UNCERTAIN}', 1, 'none', 1, now() - interval '2 days', 'grp-retention')`,
    );

    await expect
      .poll(() => sql(`select original_text from decision where id = '${old}'`), { timeout: 30_000 })
      .toMatch(/^hmac-sha256:[0-9a-f]{64}$/);
    expect(
      sql(`select normalised_text || '/' || (original_text_hashed_at is not null) from decision where id = '${old}'`),
    ).toBe("riverbank runners club/true");
    // The client's reference goes with the text (ADR 0011).
    expect(sql(`select client_ref is null from decision where id = '${old}'`)).toBe("t");
    // Inside the period nothing changes.
    expect(sql(`select original_text from decision where id = '${recent}'`)).toBe(FIXTURE.benign);

    // No provider or person can judge a hash: the deep review is refused and nothing is queued.
    const review = await request.post(`/v1/decisions/${old}/deep-review?mode=sync`, { headers: asA });
    expect(review.status()).toBe(409);
    expect((await review.json()).detail).toContain("retention");
    expect(sql(`select count(*) from deep_review where decision_id = '${old}'`)).toBe("0");
  });

  test("two concurrent deep reviews of one decision store and queue it once", async ({ request, screenText }) => {
    const id = uuid((await screenText(FIXTURE.unknown)).decisionId);
    await expect.poll(() => sql(`select count(*) from decision where id = '${id}'`)).toBe("1");

    const [first, second] = await Promise.all([
      request.post(`/v1/decisions/${id}/deep-review?mode=sync`, { headers: asA }),
      request.post(`/v1/decisions/${id}/deep-review?mode=sync`, { headers: asA }),
    ]);
    expect(first.ok() && second.ok()).toBeTruthy();
    expect(await second.json()).toEqual(await first.json());
    expect(sql(`select count(*) from deep_review where decision_id = '${id}'`)).toBe("1");
    expect(sql(`select count(*) from review_queue_item where decision_id = '${id}'`)).toBe("1");
  });
});
