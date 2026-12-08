# Codebase Concerns

## Summary

The main verified gaps are local IDE startup configuration, missing concurrency/API-level tests, and production observability for Kafka delivery. Checkout uses an explicit `cartId`; the plans now document that request contract.

## 1) Top Risks (Prioritized)

| Severity | Concern | Evidence | Impact | Suggested action |
|----------|---------|----------|--------|------------------|
| Medium | Direct VS Code launch may lack datasource settings. `application.properties` requires `DB_URL` and `DB_USERNAME`; `.env.example` does not define them; `launch.json` launches the app using `.env`. Compose supplies the URL/username only to the container. | [application.properties](../../src/main/resources/application.properties), [`.env.example`](../../.env.example), [launch.json](../../.vscode/launch.json), [compose.yaml](../../compose.yaml) | Running the JVM outside Compose can fail datasource initialization unless the developer supplies a host-reachable JDBC URL and username. The local `.env` contents were not inspected. | Choose whether direct JVM launch is supported; if yes, document/set the missing values and provide a host-reachable database, otherwise make Compose the explicit supported path. |
| Medium | No automated concurrency test covers one-active-cart creation or simultaneous checkout submission, although the plan calls for both. Existing checkout retry integration test is sequential. | [CartServiceTests.java](../../src/test/java/com/example/checkout/cart/CartServiceTests.java), [CheckoutServiceTests.java](../../src/test/java/com/example/checkout/checkout/CheckoutServiceTests.java), [CheckoutFlowIntegrationTests.java](../../src/test/java/com/example/checkout/CheckoutFlowIntegrationTests.java), [plan.md](../../plan.md) | Locking/unique-constraint behavior under concurrent requests could regress without a test. | Add PostgreSQL-backed concurrent tests for cart creation and duplicate submission. |
| Low | No CI pipeline, linter/formatter, coverage threshold, or application metrics/tracing configuration was detected. | Repository scan; [pom.xml](../../pom.xml), [HELP.md](../../HELP.md) | Build, style, test coverage, and production observability rely on manual workflows. | Add these only if required by the intended delivery/deployment process. |

## 2) Technical Debt

| Debt item | Why it exists | Where | Risk if ignored | Suggested fix |
|-----------|---------------|-------|-----------------|---------------|
| IDE launch configuration does not document/provide the DB values Compose adds | Local Compose is the documented run mode; the checked-in VS Code launch config still launches the JVM with `.env` | [launch.json](../../.vscode/launch.json), [compose.yaml](../../compose.yaml), [application.properties](../../src/main/resources/application.properties) | Developers may reproduce the datasource startup failure when launching directly | Resolve the [ASK USER] decision below and align launch configuration/documentation |
| No automated HTTP-level or concurrency suite | Existing tests focus on services and direct database behavior | [CheckoutFlowIntegrationTests.java](../../src/test/java/com/example/checkout/CheckoutFlowIntegrationTests.java), [plan.md](../../plan.md) | Route security/serialization and race behavior are less directly verified | Add tests for the agreed contract and concurrency cases |
| Kafka publisher has no metrics or alerting | Current implementation logs failed publish attempts and retries pending rows, but no production telemetry is configured | [OutboxPollingJob.java](../../src/main/java/com/example/checkout/checkout/OutboxPollingJob.java), [OutboxEventPublisher.java](../../src/main/java/com/example/checkout/checkout/OutboxEventPublisher.java) | A growing pending backlog or repeated broker failures may go unnoticed | Add metrics, alerting, and production Kafka security/topic provisioning in the deployment environment |

## 3) Security Concerns

| Risk | OWASP category (if applicable) | Evidence | Current mitigation | Gap |
|------|--------------------------------|----------|--------------------|-----|
| Runtime credentials must be supplied correctly and kept out of version control | A02: Cryptographic Failures (secret handling) | [`.gitignore`](../../.gitignore), [`.env.example`](../../.env.example), [application.properties](../../src/main/resources/application.properties) | `.env` is ignored; the example contains placeholders; JWT key length is checked at startup | [TODO] Production secret provisioning and rotation are not defined in this repository |
| Authentication logging/redaction policy is undocumented | N/A | [AuthService.java](../../src/main/java/com/example/checkout/auth/AuthService.java), [SecurityConfiguration.java](../../src/main/java/com/example/checkout/security/SecurityConfiguration.java) | Auth uses BCrypt; protected routes use stateless JWT; no logging policy is configured | [TODO] Define redaction rules before adding request/authentication logging |

## 4) Performance and Scaling Concerns

| Concern | Evidence | Current symptom | Scaling risk | Suggested improvement |
|---------|----------|-----------------|-------------|-----------------------|
| Cart and checkout writes lock user/cart rows | [UserRepository.java](../../src/main/java/com/example/checkout/persistence/UserRepository.java), [CartRepository.java](../../src/main/java/com/example/checkout/cart/CartRepository.java), [CheckoutService.java](../../src/main/java/com/example/checkout/checkout/CheckoutService.java) | No performance symptom is documented; locks serialize selected writes for the same user/cart | Contention under high write rates is [TODO] unmeasured | Keep the invariants; add load/concurrency measurements before changing lock strategy |
| No application performance test or production metrics configuration was detected | [pom.xml](../../pom.xml), [compose.yaml](../../compose.yaml) | No current measurements are recorded | Capacity and latency behavior are [TODO] unknown | Establish workload and SLOs before adding performance infrastructure |

## 5) Fragile/High-Churn Areas

Recent Git history queried through 2026-12-02 shows the most edits in `pom.xml` (5), `application.properties` (4), and `CartEntity.java`, `CartRepository.java`, `UserRepository.java`, `Dockerfile`, and selected tests (2 each) over the preceding 90 days. Treat dependency/config/schema-adjacent edits as higher regression risk and run the relevant Maven and Compose checks when those areas change.

| Area | Why fragile | Churn signal | Safe change strategy |
|------|-------------|--------------|----------------------|
| Maven dependencies | Build and runtime stack are parent-managed; test/runtime dependency scopes matter | 5 recent edits | Make focused dependency changes and verify `mvnw.cmd test` and package build |
| Datasource/application config | Required environment variables differ between direct launch and Compose | 4 recent edits | Verify both supported launch paths and validate Compose configuration |
| Cart persistence/locking | Active-cart invariant spans service locks, repository queries, and SQL constraints | 2 edits each in `CartEntity`/`CartRepository` | Test ownership, unique constraints, and concurrent cart creation together |
| Database repositories/migration tests | Schema and repository behavior must remain aligned | 2 recent edits in `UserRepository` and `DatabaseMigrationTests` | Run migration tests against PostgreSQL Testcontainers |

Evidence: [pom.xml](../../pom.xml), [application.properties](../../src/main/resources/application.properties), [CartEntity.java](../../src/main/java/com/example/checkout/cart/CartEntity.java), [CartRepository.java](../../src/main/java/com/example/checkout/cart/CartRepository.java), [UserRepository.java](../../src/main/java/com/example/checkout/persistence/UserRepository.java), and [DatabaseMigrationTests.java](../../src/test/java/com/example/checkout/DatabaseMigrationTests.java).

## 6) `[ASK USER]` Questions

1. [ASK USER] Should VS Code support launching the JVM directly outside Compose? If yes, what host-accessible PostgreSQL setup should it target? If not, should Compose be the only documented local run path?

## 7) Evidence

- [plan.md](../../plan.md)
- [application.properties](../../src/main/resources/application.properties)
- [compose.yaml](../../compose.yaml)
- [launch.json](../../.vscode/launch.json)
- [CheckoutService.java](../../src/main/java/com/example/checkout/checkout/CheckoutService.java)
- [CheckoutFlowIntegrationTests.java](../../src/test/java/com/example/checkout/CheckoutFlowIntegrationTests.java)
