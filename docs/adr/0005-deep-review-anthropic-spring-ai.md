# 0005. Deep review uses Anthropic models through Spring AI, behind a provider interface

- Status: accepted
- Date: 2026-09-19
- Deciders: Rakheen (owner)

## Context

Deep review needs an LLM with reasonable coverage of South African languages, structured output and low operational effort. Data residency under POPIA section 72 is still an open question.

## Options considered

1. **Anthropic API through Spring AI.** Quick to integrate; text leaves South Africa.
2. **AWS Bedrock.** Regional control; more setup.
3. **Stub only.** Unblocks Phase 1; defers learning about real model behaviour.

## Decision

Define a `DeepReviewProvider` interface in the app. Ship a deterministic fake for tests and an Anthropic implementation through Spring AI. Model id, timeouts and retention-related settings are configuration. No code outside the provider package may reference Spring AI or Anthropic types.

## Consequences

Switching to Bedrock or an in-region model is a new implementation, not a rewrite. Cross-border transfer needs a compliant agreement before production traffic; this is tracked in the human inbox.

## How we would know this was wrong

The residency decision lands on in-region only and no suitable Anthropic deployment exists, or Spring AI lags Spring Boot 4 compatibility.
