# Assets

## Internal authentication

assets-service is internal: only snippet-service calls it. Every request must carry the header `X-Internal-Token` with the shared secret; otherwise the answer is `401` with the API's usual `ProblemDetail` body (`application/problem+json`, `title: "Unauthorized"`). The token is compared in constant time and never logged. Only `/actuator/health` and `/actuator/health/**` are exempt.

| Env var | Default | Meaning |
|---|---|---|
| `INTERNAL_API_TOKEN` | (empty) | Shared secret, random, at least 32 characters (shorter ones start with a WARN). Must be the same value snippet-service sends. |
| `INTERNAL_AUTH_ENABLED` | `true` | `false` disables the check (tests and local only; logs one WARN line). Only `true`/`false` are accepted: any other value (`yes`, `0`, a typo, empty) stops the startup. |

With `INTERNAL_AUTH_ENABLED=true` (the default) and an empty `INTERNAL_API_TOKEN`, the service refuses to start. The local `docker-compose.yml` disables the check unless `.env` sets `INTERNAL_AUTH_ENABLED=true` and a token. Generate a token with e.g. `openssl rand -hex 32`.

## Health endpoints

Spring Boot Actuator exposes only `health`, on the application port (8080), without the internal token, and with no details or components in the body:

| Endpoint | Checks | Use |
|---|---|---|
| `GET /actuator/health/liveness` | `livenessState` only (the process is alive) | Swarm healthcheck: `curl -fsS http://localhost:8080/actuator/health/liveness` |
| `GET /actuator/health/readiness` | `readinessState` + the service's own PostgreSQL (`db`) | Readiness to take traffic |
| `GET /actuator/health` | everything registered | Manual checks |

All of them answer `200` when UP and `503` when DOWN. Azure Blob Storage is deliberately not part of readiness: it is an external service shared by every replica, so a storage hiccup would take all replicas out of rotation at once without fixing anything (and each probe would be a billable storage call). Storage failures show up as `5xx` on the asset requests themselves, which snippet-service's timeouts and circuit breaker handle.

## Azure Blob timeouts and retries

snippet-service waits for every asset request, so no Azure call may hang it. Each operation (`put`, `get`, `delete`) is a single Azure request (the container is only created when an upload hits `ContainerNotFound`), bounded as follows:

| Property / env var | Default | Meaning |
|---|---|---|
| `azure.storage.client.connect-timeout` / `AZURE_STORAGE_CONNECT_TIMEOUT` | `3s` | TCP connect |
| `azure.storage.client.response-timeout` / `AZURE_STORAGE_RESPONSE_TIMEOUT` | `5s` | Per attempt: wait for the response and for each body read/write (also the retry policy's per-try timeout) |
| `azure.storage.client.max-tries` / `AZURE_STORAGE_MAX_TRIES` | `3` | Attempts per call (exponential retry on IO errors, timeouts, 429/500/503) |
| `azure.storage.client.retry-delay` / `AZURE_STORAGE_RETRY_DELAY` | `200ms` | First backoff (then 400 ms) |
| `azure.storage.client.max-retry-delay` / `AZURE_STORAGE_MAX_RETRY_DELAY` | `1s` | Backoff cap |
| `azure.storage.client.operation-timeout` / `AZURE_STORAGE_OPERATION_TIMEOUT` | `8s` | Hard cap per call, retries included |
| `spring.datasource.hikari.connection-timeout` / `DB_CONNECTION_TIMEOUT_MS` | `3000` | Max wait for a pooled DB connection (Hikari default: 30 s) |

Worst case for one asset request is therefore about 8 s (16 s on the very first upload to a missing container), below snippet-service's default 10 s read timeout, and it ends in a `5xx` that snippet-service counts as a failure. Without this, the SDK defaults allowed minutes per call (no per-try timeout, 60 s response timeout, 4 tries with backoff up to 120 s, and up to 4 sequential Azure calls per request).

## Container image

The runtime stage extends `ghcr.io/tp1-2-ingsis/monitoring-config` (eclipse-temurin 21 JRE on Ubuntu + the New Relic agent in `/opt/newrelic`) and runs as the unprivileged system user `spring:spring`, not root.

- The only path the process writes to is `/tmp` (`java.io.tmpdir`): Tomcat's work directories, the native libraries Netty extracts for the Azure SDK's HTTP client, and the jars the New Relic agent unpacks at startup. The agent logs to STDOUT (`NEW_RELIC_LOG_FILE_NAME=STDOUT`, set by the base image), so it needs no log directory.
- `/app` (the jar) and `/opt/newrelic` stay owned by root and are only read. `HOME` (`/home/spring`) does not exist and nothing writes to it.
- If the container is ever run with a read-only root filesystem, mount a writable tmpfs on `/tmp` (without `noexec`, or Netty falls back to its pure-Java transport and TLS).

## Delivery and releases

Images live in `ghcr.io/tp1-2-ingsis/assets`. Pull requests target `dev`.

- **Push to `dev`** (`cd.yml`): builds the image, tags it `dev-<sha7>` and `dev`, and deploys it to the dev VM.
- **Promotion to prod**: fast-forward `main` to `dev`, so prod runs the exact commit (and image) tested in dev:
  ```bash
  git checkout main && git pull --ff-only && git merge --ff-only origin/dev && git push origin main
  ```
  CD on `main` re-tags `dev-<sha7>` as `<sha7>` and `latest` without rebuilding (`docker buildx imagetools create`). If that image does not exist (a hotfix pushed straight to `main`) it warns and builds from source as before. CI still runs the tests on the push.
- **Deploy**: `docker service update --detach=false` waits for the rollout; the job fails with an error if the update fails or Swarm ends in `rollback_completed`, `rollback_paused` or `paused`.
- **Release** (`release.yml`): after CD on `main` finished for the commit, bump `version` in `build.gradle` (SemVer) through a normal PR, promote it, then tag the promoted commit:
  ```bash
  git tag -a v1.1.0 -m "assets 1.1.0" origin/main && git push origin v1.1.0
  ```
  The workflow checks the tag is on `main`, re-tags `<sha7>` as `1.1.0` (it fails if `<sha7>` was never published) and creates the GitHub release with generated notes (`.github/release.yml`).

## Dev tooling

Quality gates, all wired into `./gradlew check` (and therefore CI):

- **Formatter:** Spotless with google-java-format and unused-import removal. Run `./gradlew spotlessApply` to format; `check` fails if the code is not formatted.
- **Linter:** Checkstyle (`config/checkstyle/checkstyle.xml`), zero warnings allowed.
- **Coverage:** JaCoCo report (`build/reports/jacoco/test/html`) and a verification that fails the build below 80% line coverage. Only the Spring Boot entry point (`AssetsApplication`) is excluded.
- **Pre-commit hook:** `.githooks/pre-commit` runs `./gradlew check`. It is installed automatically (`core.hooksPath`) when compiling, or manually with `./gradlew installGitHooks`.

Tests use the `test` profile: H2 in memory and an in-memory blob storage, so no PostgreSQL or Azure is needed.
