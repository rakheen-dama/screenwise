# Configuration reference

Every setting the service reads, with the environment variable that sets it, its default and a safe range. `ConfigurationReferenceTest` fails when a property the app binds (a `@ConfigurationProperties` record, a `@Scheduled` placeholder or a `@ConditionalOnProperty` name) is missing from the tables below, when a table names a `screenwise.*` property the app does not bind, or when an environment variable is not the one Spring derives.

**Environment variables.** Spring's relaxed binding: dots become underscores, dashes are dropped, all upper case; a list index is a number between underscores (`SCREENWISE_CONSOLE_USERS_0_USERNAME`). An em dash means no variable can set it reliably, because environment variables lower-case map keys and cannot hold a dash (client ids such as `client-a` do). Put those in a mounted file named by `SPRING_CONFIG_ADDITIONAL_LOCATION` (for example `file:/run/config/screenwise.yml`) or in `SPRING_APPLICATION_JSON`.

**Profiles.** `SPRING_PROFILES_ACTIVE=prod` on every deployed instance, staging included (`application-prod.yml`: forwarded headers from the proxy, `Secure` session cookie). No profile on prof-dev. `e2e` only on prof-test: the app refuses it unless `SCREENWISE_STACK=prof-test` is set too and `e2e` is the only profile (`TestProfileGuard`). Never set `SCREENWISE_STACK` anywhere else.

Start-up checks every `screenwise.*` record for what would break the service: required values, signs, and ordering (for example `retry-max` at least `retry-initial`). A failed check stops the service with a message naming the property, never its value. The safe ranges below are recommendations; the code does not enforce them.

## Required

| Property | Environment variable | Default | Safe range and notes |
| --- | --- | --- | --- |
| `spring.datasource.url` | `SPRING_DATASOURCE_URL` | none; start-up fails | `jdbc:postgresql://<host>:5432/<db>`; connection options (`sslmode`, `logServerErrorDetail=false`) go here so the version listener sees them too |
| `spring.datasource.username` | `SPRING_DATASOURCE_USERNAME` | none | A role that is neither owner nor superuser in production (`operations.md`, Audit log) |
| `spring.datasource.password` | `SPRING_DATASOURCE_PASSWORD` | none | From the secret store |
| `screenwise.api.auth.issuer` | `SCREENWISE_API_AUTH_ISSUER` | none; start-up fails | Exactly the `iss` of the tokens, for example `https://<issuer>/realms/screenwise` |
| `screenwise.api.auth.audience` | `SCREENWISE_API_AUTH_AUDIENCE` | none; start-up fails | `screenwise-api` |
| `screenwise.api.auth.jwk-set-uri` | `SCREENWISE_API_AUTH_JWKSETURI` | none | http or https; exactly one of this and `public-key-location`. Fetched at start-up and cached (ADR 0010) |
| `screenwise.api.auth.public-key-location` | `SCREENWISE_API_AUTH_PUBLICKEYLOCATION` | none | A PEM resource that exists, for example `file:/run/secrets/issuer.pem`; rotation is a new file and a restart |

## Client API

| Property | Environment variable | Default | Safe range and notes |
| --- | --- | --- | --- |
| `screenwise.api.auth.client-id-claim` | `SCREENWISE_API_AUTH_CLIENTIDCLAIM` | `client_id` | The claim naming the calling client; Keycloak uses `azp` |
| `screenwise.api.auth.authorities-claim` | `SCREENWISE_API_AUTH_AUTHORITIESCLAIM` | `scope` | The claim holding `screenwise.*` scopes |
| `screenwise.api.max-request-size` | `SCREENWISE_API_MAXREQUESTSIZE` | `8KB` | 4KB to 64KB; a valid screen request is under 3 KB |
| `screenwise.api.rate-limits.screen.capacity` | `SCREENWISE_API_RATELIMITS_SCREEN_CAPACITY` | `100` | At least 1; the burst per client and instance |
| `screenwise.api.rate-limits.screen.per-second` | `SCREENWISE_API_RATELIMITS_SCREEN_PERSECOND` | `50` | Above 0; per client and instance, so N instances allow N times this |
| `screenwise.api.rate-limits.deep-review.capacity` | `SCREENWISE_API_RATELIMITS_DEEPREVIEW_CAPACITY` | `20` | At least 1 |
| `screenwise.api.rate-limits.deep-review.per-second` | `SCREENWISE_API_RATELIMITS_DEEPREVIEW_PERSECOND` | `5` | Above 0; deep review costs LLM spend from Phase 2 |
| `screenwise.api.rate-limits.appeal.capacity` | `SCREENWISE_API_RATELIMITS_APPEAL_CAPACITY` | `10` | At least 1 |
| `screenwise.api.rate-limits.appeal.per-second` | `SCREENWISE_API_RATELIMITS_APPEAL_PERSECOND` | `1` | Above 0; appeals land in the shared human queue |
| `screenwise.api.rate-limits.clients.<name>.screen.capacity` | — | the global value | Override for one client id; any of the six may be left out |
| `screenwise.api.rate-limits.clients.<name>.screen.per-second` | — | the global value | As above |
| `screenwise.api.rate-limits.clients.<name>.deep-review.capacity` | — | the global value | As above |
| `screenwise.api.rate-limits.clients.<name>.deep-review.per-second` | — | the global value | As above |
| `screenwise.api.rate-limits.clients.<name>.appeal.capacity` | — | the global value | As above |
| `screenwise.api.rate-limits.clients.<name>.appeal.per-second` | — | the global value | As above |

## Screening snapshot and cache

| Property | Environment variable | Default | Safe range and notes |
| --- | --- | --- | --- |
| `screenwise.snapshot.poll-interval` | `SCREENWISE_SNAPSHOT_POLLINTERVAL` | `60s` | 15s to 5m; the fallback check for missed notifications, and the listener's keep-alive |
| `screenwise.snapshot.reconnect-delay` | `SCREENWISE_SNAPSHOT_RECONNECTDELAY` | `5s` | 1s to the poll interval |
| `screenwise.snapshot.reconnect-max-delay` | `SCREENWISE_SNAPSHOT_RECONNECTMAXDELAY` | `60s` | At least `reconnect-delay`, at most the poll interval |
| `screenwise.snapshot.allow-empty-lexicon` | `SCREENWISE_SNAPSHOT_ALLOWEMPTYLEXICON` | `false` | Keep `false` in every deployed environment: with `true`, an instance with no lexicon takes traffic and sends everything to REVIEW. Only prof-dev sets it |
| `screenwise.result-cache.maximum-size` | `SCREENWISE_RESULTCACHE_MAXIMUMSIZE` | `10000` | 0 (off) to 100000; each entry holds screened text in memory |
| `screenwise.result-cache.expire-after-write` | `SCREENWISE_RESULTCACHE_EXPIREAFTERWRITE` | `10m` | 0 (off) to 1h |

## Decisions, partitions and retention

| Property | Environment variable | Default | Safe range and notes |
| --- | --- | --- | --- |
| `screenwise.decisions.queue-capacity` | `SCREENWISE_DECISIONS_QUEUECAPACITY` | `10000` | 1000 to 100000; decisions held in memory during a database outage, lost if the process dies; beyond it `/v1/screen` answers 503 (ADR 0011) |
| `screenwise.decisions.batch-size` | `SCREENWISE_DECISIONS_BATCHSIZE` | `200` | 50 to 1000 |
| `screenwise.decisions.retry-initial` | `SCREENWISE_DECISIONS_RETRYINITIAL` | `100ms` | Positive |
| `screenwise.decisions.retry-max` | `SCREENWISE_DECISIONS_RETRYMAX` | `30s` | At least `retry-initial` |
| `screenwise.decisions.stop-timeout` | `SCREENWISE_DECISIONS_STOPTIMEOUT` | `20s` | 0 to 25s; must fit inside Spring's 30 s shutdown phase and the orchestrator's grace period |
| `screenwise.decisions.partition-schedule` | `SCREENWISE_DECISIONS_PARTITIONSCHEDULE` | `0 17 0 * * *` | Spring cron, UTC; at least daily |
| `screenwise.retention.enabled` | `SCREENWISE_RETENTION_ENABLED` | `false` | `true` before the first production traffic (owner: 24 months) |
| `screenwise.retention.period` | `SCREENWISE_RETENTION_PERIOD` | none | Required when enabled: `730d` (owner, 2026-09-26) |
| `screenwise.retention.salt` | `SCREENWISE_RETENTION_SALT` | none | Required when enabled: at least 32 random characters from the secret store; never changed once set |
| `screenwise.retention.batch-size` | `SCREENWISE_RETENTION_BATCHSIZE` | `500` | 100 to 5000 |
| `screenwise.retention.schedule` | `SCREENWISE_RETENTION_SCHEDULE` | `0 30 2 * * *` | Spring cron, UTC; daily |

## Console, deep review and test-only

| Property | Environment variable | Default | Safe range and notes |
| --- | --- | --- | --- |
| `screenwise.console.users[n].username` | `SCREENWISE_CONSOLE_USERS_<N>_USERNAME` | no users | Shadow mode configures none (`deploy.md`). Unique; not `seed`, `import` or `migration` |
| `screenwise.console.users[n].password` | `SCREENWISE_CONSOLE_USERS_<N>_PASSWORD` | — | `{bcrypt}`, `{argon2@SpringSecurity_v5_8}`, `{pbkdf2@SpringSecurity_v5_8}` or `{scrypt@SpringSecurity_v5_8}` hash; `{noop}` only under `e2e` |
| `screenwise.console.users[n].roles` | `SCREENWISE_CONSOLE_USERS_<N>_ROLES` | — | Comma-separated from `reviewer`, `lexicon_editor`, `legal_editor`, `approver`, `auditor` |
| `screenwise.deep-review.provider` | `SCREENWISE_DEEPREVIEW_PROVIDER` | unset: every deep review escalates to the human queue | Only `fake`, and only under `e2e`; a real provider arrives in Phase 2 |
| `screenwise.seed.path` | `SCREENWISE_SEED_PATH` | unset | `e2e` only; start-up stops if it is set under any other profile. Deployed data arrives by the import command (`import.md`) |

## Spring, server and JVM settings the deployment touches

| Property | Environment variable | Default | Safe range and notes |
| --- | --- | --- | --- |
| `spring.profiles.active` | `SPRING_PROFILES_ACTIVE` | none | `prod` when deployed (see Profiles) |
| `spring.datasource.hikari.maximum-pool-size` | `SPRING_DATASOURCE_HIKARI_MAXIMUMPOOLSIZE` | `10` | 5 to 30 per instance; the screening path never uses the pool (`operations.md`, Connection pool). Instances times pool size plus one listener each must stay under Postgres's `max_connections` |
| `spring.datasource.hikari.connection-timeout` | `SPRING_DATASOURCE_HIKARI_CONNECTIONTIMEOUT` | `3000` (ms) | 1000 to 5000; bounded so a silent database fails calls (ADR 0011) |
| `spring.datasource.hikari.validation-timeout` | `SPRING_DATASOURCE_HIKARI_VALIDATIONTIMEOUT` | `2000` (ms) | Below `connection-timeout` |
| `spring.datasource.hikari.data-source-properties.socketTimeout` | — | `15` (s) | 10 to 60; a mixed-case map key, so change it in a file or in the JDBC URL |
| `server.forward-headers-strategy` | `SERVER_FORWARDHEADERSSTRATEGY` | none; `native` under `prod` | `native` only behind a proxy that sets `X-Forwarded-Proto` itself; otherwise a client could claim https |
| `server.tomcat.remoteip.internal-proxies` | `SERVER_TOMCAT_REMOTEIP_INTERNALPROXIES` | Boot's private ranges, IPv4 and IPv6 (10/8, 172.16/12, 192.168/16, 169.254/16, 127/8, 100.64/10, loopback, link-local and unique-local) | Narrow it to the proxy's addresses when the network holds other hosts |
| `server.servlet.session.cookie.secure` | `SERVER_SERVLET_SESSION_COOKIE_SECURE` | unset; `true` under `prod` | `true` whenever the console is served over https |
| `server.max-http-request-header-size` | `SERVER_MAXHTTPREQUESTHEADERSIZE` | `8KB` | 8KB to 16KB; a JWT is typically 1 to 2 KB |
| `server.tomcat.max-swallow-size` | `SERVER_TOMCAT_MAXSWALLOWSIZE` | `2MB` | 64KB to 2MB; how much of a refused body Tomcat drains |
| `spring.lifecycle.timeout-per-shutdown-phase` | `SPRING_LIFECYCLE_TIMEOUTPERSHUTDOWNPHASE` | `30s` | Keep below the orchestrator's grace period (`deploy.md`) |
| `management.endpoint.health.show-details` | `MANAGEMENT_ENDPOINT_HEALTH_SHOWDETAILS` | `when-authorized` (a `screenwise.ops` token); `always` under `e2e` | Never `always` in a deployed environment |
| `logging.level.za.co.screenwise` | `LOGGING_LEVEL_ZA_CO_SCREENWISE` | `INFO` | `DEBUG` only where the log is not shipped: DEBUG lines can carry exception messages that quote input |

`JAVA_TOOL_OPTIONS` defaults to `-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError` in the image. Replace the whole value to change it, and keep both flags. Heap is then three quarters of the container's memory limit. An out-of-memory error ends the process, so the orchestrator restarts it instead of leaving a half-working JVM in traffic.
