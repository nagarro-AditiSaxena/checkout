# Testing Patterns

## Summary

Tests use JUnit Jupiter assertions, Mockito for service-level doubles, and PostgreSQL Testcontainers for database-backed migration and checkout-flow checks. Docker-dependent tests are disabled when Docker is unavailable.

## 1) Test Stack and Commands

- Primary test framework: JUnit Jupiter, supplied through the Spring Boot test starter.
- Assertion/mocking tools: JUnit Jupiter assertions and Mockito; Testcontainers JUnit/PostgreSQL modules are test-scoped dependencies.
- Commands:

```text
mvnw.cmd test
mvnw.cmd package
```

On macOS/Linux, [HELP.md](../../HELP.md) documents `./mvnw test`. It does not document separate unit/integration selectors or a coverage command.

## 2) Test Layout

- Test files are in `src/test/java/com/example/checkout/` and mirror production feature packages.
- Naming convention: class/file names end in `Tests`, such as `CheckoutServiceTests`.
- Test setup is mostly local to each test class. PostgreSQL container properties are registered with `@DynamicPropertySource` in the database-backed tests.
- Representative files: [AuthServiceTests.java](../../src/test/java/com/example/checkout/auth/AuthServiceTests.java), [CheckoutFlowIntegrationTests.java](../../src/test/java/com/example/checkout/CheckoutFlowIntegrationTests.java), and [DatabaseMigrationTests.java](../../src/test/java/com/example/checkout/DatabaseMigrationTests.java).

## 3) Test Scope Matrix

| Scope | Covered? | Typical target | Notes |
|-------|----------|----------------|-------|
| Unit/service | Yes | Auth, cart, checkout, JWT token logic | Service dependencies are mocked in service tests; JWT test creates and decodes a token. |
| Database integration | Yes | Flyway schema and checkout persistence/outbox transaction | PostgreSQL Testcontainers; disabled when Docker is unavailable. |
| HTTP/API integration | [TODO] | Controller routes, security filter behavior, JSON/status mapping | No HTTP client/MockMvc API tests were found in the test sources reviewed. |
| Concurrency | No current test found | Active-cart creation and duplicate checkout submission | The plan calls for these tests; the existing flow tests exercise retry sequentially. |
| End-to-end | No current test found | Register → login → cart → checkout through HTTP | [HELP.md](../../HELP.md) documents manual smoke testing context but no automated HTTP E2E suite is present. |

## 4) Mocking and Isolation Strategy

- Service tests instantiate Mockito mocks for repositories and token service; they do not start a Spring context.
- Database tests use a PostgreSQL container and inject its connection properties dynamically.
- `@Testcontainers(disabledWithoutDocker = true)` skips container-backed tests when Docker is unavailable.
- Database-backed integration tests set a test-only JWT secret through test configuration.
- Common environment limitation: Docker-dependent tests do not execute when Docker is unavailable, per [HELP.md](../../HELP.md).

## 5) Coverage and Quality Signals

- Coverage tool + threshold: [TODO] No coverage plugin or threshold is configured in [pom.xml](../../pom.xml).
- Current reported coverage: [TODO] No coverage report is configured or recorded.
- Known gaps: no concurrent cart/checkout tests despite the plan, and no automated HTTP-level test suite was found. Evidence: [plan.md](../../plan.md), [CartServiceTests.java](../../src/test/java/com/example/checkout/cart/CartServiceTests.java), and [CheckoutFlowIntegrationTests.java](../../src/test/java/com/example/checkout/CheckoutFlowIntegrationTests.java).

## 6) Evidence

- [pom.xml](../../pom.xml)
- [HELP.md](../../HELP.md)
- [CheckoutFlowIntegrationTests.java](../../src/test/java/com/example/checkout/CheckoutFlowIntegrationTests.java)
- [DatabaseMigrationTests.java](../../src/test/java/com/example/checkout/DatabaseMigrationTests.java)
- [CheckoutServiceTests.java](../../src/test/java/com/example/checkout/checkout/CheckoutServiceTests.java)
