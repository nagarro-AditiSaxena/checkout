# Coding Conventions

## Summary

Java types and files use PascalCase; methods and fields use camelCase. Feature packages contain controllers, services, records, entities, and repositories. No formatter or linter configuration is present, so several style choices are observed rather than enforced.

## 1) Naming Rules

| Item | Rule | Example | Evidence |
|------|------|---------|----------|
| Files/types | PascalCase Java type names | `CheckoutService.java`, `CheckoutService` | [CheckoutService.java](../../src/main/java/com/example/checkout/checkout/CheckoutService.java) |
| Methods/fields | camelCase | `getCheckout`, `checkoutItems` | [CheckoutService.java](../../src/main/java/com/example/checkout/checkout/CheckoutService.java) |
| Constants | Uppercase with underscores | `EVENT_TYPE`, `EVENT_VERSION` | [CheckoutService.java](../../src/main/java/com/example/checkout/checkout/CheckoutService.java) |
| Environment variables | Uppercase with underscores | `DB_URL`, `JWT_SECRET` | [compose.yaml](../../compose.yaml), [`.env.example`](../../.env.example) |
| Tests | PascalCase ending in `Tests` | `CartServiceTests` | [CartServiceTests.java](../../src/test/java/com/example/checkout/cart/CartServiceTests.java) |

## 2) Formatting and Linting

- Formatter: [TODO] No formatter configuration detected.
- Linter: [TODO] No linter configuration detected.
- Enforced source rules: [TODO] No repository-specific formatting or lint rules are configured.
- Observed formatting: Java source uses tab indentation and braces on the same line as declarations/control structures.
- Build/test commands: `mvnw.cmd package` and `mvnw.cmd test` on Windows; `./mvnw package` and `./mvnw test` on macOS/Linux. See [HELP.md](../../HELP.md).

## 3) Import and Module Conventions

- No import-order or alias policy is enforced by configuration.
- Representative files group standard Java imports, framework imports, and project imports with blank lines. See [AuthService.java](../../src/main/java/com/example/checkout/auth/AuthService.java).
- Feature code is organized under `auth`, `cart`, and `checkout`; shared concerns are under `api`, `persistence`, and `security`.
- [TODO] No explicit public-export/barrel policy is applicable or documented for this Java project.

## 4) Error and Logging Conventions

- Application errors use `ApiException` with an HTTP status and stable error code; `ApiExceptionHandler` serializes those and validation failures as `ApiError` JSON.
- Invalid/missing authentication is serialized by `JsonAuthenticationEntryPoint` as a generic 401 response.
- No project-specific logging format or required context fields are documented. [TODO] Confirm whether structured application logging is required.
- No explicit sensitive-data redaction policy is documented. [TODO] Define logging/redaction rules before adding request or authentication logging.

Evidence: [ApiException.java](../../src/main/java/com/example/checkout/api/ApiException.java), [ApiExceptionHandler.java](../../src/main/java/com/example/checkout/api/ApiExceptionHandler.java), and [JsonAuthenticationEntryPoint.java](../../src/main/java/com/example/checkout/security/JsonAuthenticationEntryPoint.java).

## 5) Testing Conventions

- Test files are under `src/test/java` and mirror production package names; names end in `Tests`.
- Service unit tests create Mockito mocks directly. PostgreSQL integration/migration tests use Testcontainers and are disabled when Docker is unavailable.
- No coverage threshold or coverage plugin is configured. [TODO] Confirm whether coverage reporting or a threshold is expected.

Evidence: [AuthServiceTests.java](../../src/test/java/com/example/checkout/auth/AuthServiceTests.java), [CheckoutFlowIntegrationTests.java](../../src/test/java/com/example/checkout/CheckoutFlowIntegrationTests.java), and [pom.xml](../../pom.xml).

## 6) Evidence

- [pom.xml](../../pom.xml)
- [AuthService.java](../../src/main/java/com/example/checkout/auth/AuthService.java)
- [ApiExceptionHandler.java](../../src/main/java/com/example/checkout/api/ApiExceptionHandler.java)
- [CartServiceTests.java](../../src/test/java/com/example/checkout/cart/CartServiceTests.java)
