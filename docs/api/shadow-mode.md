# Shadow mode: notes for a first client

In Phase 1 you call Screenwise on real traffic, but you do not act on its answers (`docs/design/15-delivery-risks.md`, *Shadow mode first*). Your users see no difference. We learn from real traffic: false positives come out safely, we get a first honest resolution rate, and we build the corpus the later phases tune on. `openapi.yaml` is the full contract, and `docs/design/03-api.md` explains it.

## What you do

1. **Get credentials.** We register a client for you in our token issuer and hand over its id and secret out of band. Ask for the scopes `screenwise.screen` and `screenwise.read`, and use the client-credentials grant. Cache the token until shortly before it expires; do not fetch one per call.
2. **Call `POST /v1/screen` for every group name**, at the point where your own check runs today:
   ```json
   { "text": "<the name as typed>", "textType": "GROUP_NAME", "clientRef": "<your id for this name>" }
   ```
   - `clientRef` is your own reference for the thing being named: a group id, or a request id. Send it every time. A retry with the same `clientRef` and text returns the same `decisionId` and records nothing new, as long as the answer's versions have not changed in between, so retries are safe. After a lexicon or policy update, the same call is a new decision with a new id. Keep every id you receive, rather than one per `clientRef`. Do not put personal data in it; an opaque id is enough.
   - Leave out `policyProfile` (you get `default`) unless we agree another profile with you.
   - Set a client timeout of about 500 ms, and do not retry more than once. The service answers in tens of milliseconds, and in shadow mode a missing answer costs nothing.
3. **Ignore the verdict.** Do what you do today, whatever `verdict` and `recommendedAction` say. Do not show them to users. Do not call deep review or appeal: shadow mode needs no reviewer, and the REVIEW queue is not staffed yet.
4. **Keep the `decisionId`** next to your record of the name, together with what your own process decided: allowed, rejected, renamed by the user, reported later, removed by a moderator, and when. That record is what the comparison runs on.
5. **Treat errors as "no answer".** Details are in the table below; none of these changes what your users see.

| Status | Meaning | Your action |
| --- | --- | --- |
| 400 | The request is invalid (for example empty text or over 100 characters). The problem detail says which field, never the text | Log the field, not the text |
| 401 | The token is missing, expired or for another audience | Fetch a new token |
| 403 | The token lacks the call's scope | Tell us |
| 406 | The `Accept` header asks for something other than JSON | Send `Accept: application/json` (or none) |
| 413 | The body is over 8 KB | A fault in your client; a valid request is under 3 KB |
| 415 | The body is not `application/json` | Send `Content-Type: application/json` |
| 429 | Over your rate limit | Back off for `Retry-After` |
| 503 | The service cannot record a decision just now | Back off for `Retry-After` |

## What we do with it

- Every call is stored as a decision with its verdict, reason codes, scores and the lexicon, model and policy versions it was made under. The text is replaced by a salted hash after 24 months (retention).
- **Comparing results.** Periodically you send us, or we agree an export of, `decisionId` and your outcome for each name. We join that to our decisions and count the following:
  - how often we would have blocked something you allowed and nobody complained about (our false positives);
  - how often we allowed something you later removed (our misses);
  - how many decisions ended in REVIEW, which is the share a human would have had to look at.

  Our reviewers label a sample, and the labelled items feed the golden set that later versions are measured against. Because every decision names its versions, we can also tell you how a later version would have answered the same traffic.
- **Reading a decision back.** `GET /v1/decisions/{id}` (`screenwise.read`) returns a decision's current state at any time. In shadow mode it rarely changes, because nobody reviews.

## Leaving shadow mode

We agree it with you from the comparison numbers, per verdict. A common first step is to act on BLOCK only and still ignore REVIEW, then to add deep review and the human queue in Phase 2. Nothing in your call changes: you start using the answer you already get.
