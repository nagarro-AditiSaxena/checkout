# Codebase Structure

## Summary

This is a single Maven/Spring Boot application. Runtime Java is under `src/main/java`, configuration and Flyway SQL are under `src/main/resources`, and tests mirror the feature packages under `src/test/java`.

## 1) Top-Level Map

| Path | Purpose | Evidence |
|------|---------|----------|
| `src/main/java/com/example/checkout/` | Application entry point and Java packages | [CheckoutApplication.java](../../src/main/java/com/example/checkout/CheckoutApplication.java) |
| `src/main/resources/` | Spring configuration and database migrations | [application.properties](../../src/main/resources/application.properties), [V1__create_checkout_schema.sql](../../src/main/resources/db/migration/V1__create_checkout_schema.sql) |
| `src/test/java/com/example/checkout/` | Unit/service, database migration, and flow integration tests | [CheckoutFlowIntegrationTests.java](../../src/test/java/com/example/checkout/CheckoutFlowIntegrationTests.java) |
| `postman/` | Local API request collection | [checkout-local.postman_collection.json](../../postman/checkout-local.postman_collection.json) |
| `docs/codebase/` | Codebase reference documents | This document set |
| Root build/runtime files | Maven, Docker, Compose, local setup documentation | [pom.xml](../../pom.xml), [Dockerfile](../../Dockerfile), [compose.yaml](../../compose.yaml), [HELP.md](../../HELP.md) |

`target/` is generated build output and is ignored by [`.gitignore`](../../.gitignore); it is not source structure.

## 2) Entry Points

- Main runtime entry: [CheckoutApplication.java](../../src/main/java/com/example/checkout/CheckoutApplication.java), class `CheckoutApplication`.
- Secondary runtime entry points: None found in the repository source tree.
- Entry selection: `spring-boot-maven-plugin` packages the app; the Docker image starts `com.example.checkout.CheckoutApplication` through its packaged JAR. Local VS Code launch configuration names the same main class. See [pom.xml](../../pom.xml), [Dockerfile](../../Dockerfile), and [launch.json](../../.vscode/launch.json).

## 3) Module Boundaries

| Boundary | What belongs here | What must not be here |
|----------|-------------------|------------------------|
| `api` | Shared API exceptions, error response record, and exception handler | Feature-specific persistence is not present in this package; no formal prohibition is encoded. |
| `auth` | Registration/login routes, auth service, request/response records | Cart and checkout operations are implemented in their own packages. |
| `cart` | Cart routes, service, entities, repositories, and view/request records | Authentication and checkout-session creation are handled in other packages. |
| `checkout` | Checkout routes, service, session/snapshot/outbox entities and repositories | External order/payment/inventory work is outside current source and is excluded by the plan. |
| `persistence` | User entity and user repository | HTTP route handling is in feature packages. |
| `security` | Stateless security filter-chain setup, JWT encoder/decoder/service, authentication entry point | Cart and checkout business behavior is in feature packages. |

The table reflects the current package contents. [TODO] No architecture test or module rule enforces these boundaries. The intended service scope is documented in [plan.md](../../plan.md).

## 4) Naming and Organization Rules

- File naming: Java source and test types use PascalCase names, for example `CartService.java` and `CartServiceTests.java`.
- Directory organization: packages are feature-oriented (`auth`, `cart`, `checkout`) with shared `api`, `persistence`, and `security` packages.
- Type names use PascalCase; methods and fields use camelCase; constants use uppercase underscore names; environment variables use uppercase underscore names.
- Request/response values are represented by Java records in several API packages.
- No Java import aliasing or path-alias configuration is present in the Maven project.
- Generated output stays in `target/` and is not part of the source tree.

Evidence: [CartService.java](../../src/main/java/com/example/checkout/cart/CartService.java), [CheckoutService.java](../../src/main/java/com/example/checkout/checkout/CheckoutService.java), [CheckoutRequest.java](../../src/main/java/com/example/checkout/checkout/CheckoutRequest.java), and [pom.xml](../../pom.xml).

## 5) Evidence

- [CheckoutApplication.java](../../src/main/java/com/example/checkout/CheckoutApplication.java)
- [AuthController.java](../../src/main/java/com/example/checkout/auth/AuthController.java)
- [CartController.java](../../src/main/java/com/example/checkout/cart/CartController.java)
- [CheckoutController.java](../../src/main/java/com/example/checkout/checkout/CheckoutController.java)
- [launch.json](../../.vscode/launch.json)
- [HELP.md](../../HELP.md)
