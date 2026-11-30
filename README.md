# Assets

## Container image

The runtime stage extends `ghcr.io/tp1-2-ingsis/monitoring-config` (eclipse-temurin 21 JRE on Ubuntu + the New Relic agent in `/opt/newrelic`) and runs as the unprivileged system user `spring:spring`, not root.

- The only path the process writes to is `/tmp` (`java.io.tmpdir`): Tomcat's work directories, the native libraries Netty extracts for the Azure SDK's HTTP client, and the jars the New Relic agent unpacks at startup. The agent logs to STDOUT (`NEW_RELIC_LOG_FILE_NAME=STDOUT`, set by the base image), so it needs no log directory.
- `/app` (the jar) and `/opt/newrelic` stay owned by root and are only read. `HOME` (`/home/spring`) does not exist and nothing writes to it.
- If the container is ever run with a read-only root filesystem, mount a writable tmpfs on `/tmp` (without `noexec`, or Netty falls back to its pure-Java transport and TLS).

## Dev tooling

Quality gates, all wired into `./gradlew check` (and therefore CI):

- **Formatter:** Spotless with google-java-format and unused-import removal. Run `./gradlew spotlessApply` to format; `check` fails if the code is not formatted.
- **Linter:** Checkstyle (`config/checkstyle/checkstyle.xml`), zero warnings allowed.
- **Coverage:** JaCoCo report (`build/reports/jacoco/test/html`) and a verification that fails the build below 80% line coverage. Only the Spring Boot entry point (`AssetsApplication`) is excluded.
- **Pre-commit hook:** `.githooks/pre-commit` runs `./gradlew check`. It is installed automatically (`core.hooksPath`) when compiling, or manually with `./gradlew installGitHooks`.

Tests use the `test` profile: H2 in memory and an in-memory blob storage, so no PostgreSQL or Azure is needed.
