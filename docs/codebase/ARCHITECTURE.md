# Architecture

## Summary

Checkout is a Spring Boot HTTP service organized by feature packages and a controller → service → repository/data flow. Checkout submission saves a local session, item snapshot, cart transition, and pending `OrderRequested` outbox event in one transaction. A scheduled publisher sends pending events to Kafka.

## 1) Architectural Style

- Primary style: layered request/response service, with feature-oriented Java packages.
- Evidence: controllers delegate to services; services use Spring Data repositories; repositories map to PostgreSQL entities. See [CartController.java](../../src/main/java/com/example/checkout/cart/CartController.java), [CartService.java](../../src/main/java/com/example/checkout/cart/CartService.java), and [CartRepository.java](../../src/main/java/com/example/checkout/cart/CartRepository.java).
- Primary constraints:
  1. Hibernate validates rather than mutates the schema; Flyway owns schema migration. See [application.properties](../../src/main/resources/application.properties).
  2. Protected routes use stateless JWT authentication; signing material must be at least 32 UTF-8 bytes. See [SecurityConfiguration.java](../../src/main/java/com/example/checkout/security/SecurityConfiguration.java) and [JwtConfiguration.java](../../src/main/java/com/example/checkout/security/JwtConfiguration.java).
  3. Compose runs Checkout, PostgreSQL, and a single-node Kafka broker for local development. Checkout is a producer only; it does not implement the Order consumer or downstream service calls.

## 2) System Flow

```text
HTTP request
  -> Spring Security / JWT validation
  -> feature controller and validated request record
  -> transactional application service
  -> Spring Data repository / JPA entity
  -> PostgreSQL
  -> response record or shared JSON error
```

1. Spring Boot starts from `CheckoutApplication`; Spring component scanning creates security, controller, service, and repository beans. See [CheckoutApplication.java](../../src/main/java/com/example/checkout/CheckoutApplication.java).
2. The security filter chain permits only registration and login without authentication. Other routes require a valid JWT; the subject is parsed as the user UUID. See [SecurityConfiguration.java](../../src/main/java/com/example/checkout/security/SecurityConfiguration.java) and [CartController.java](../../src/main/java/com/example/checkout/cart/CartController.java).
3. Controllers accept validated request records and delegate to feature services. Responses use view/response records rather than returning JPA entities. See [AuthController.java](../../src/main/java/com/example/checkout/auth/AuthController.java), [RegisterRequest.java](../../src/main/java/com/example/checkout/auth/RegisterRequest.java), and [CartView.java](../../src/main/java/com/example/checkout/cart/CartView.java).
4. Services apply ownership and state checks inside transactions. Cart writes lock the user row before finding or creating an active cart. Checkout locks the user and requested owned cart before checking for an existing session. See [CartService.java](../../src/main/java/com/example/checkout/cart/CartService.java) and [CheckoutService.java](../../src/main/java/com/example/checkout/checkout/CheckoutService.java).
5. Checkout persists a session, item snapshot, submitted-cart state, and versioned `OrderRequested` payload in the same transaction. See [CheckoutService.java](../../src/main/java/com/example/checkout/checkout/CheckoutService.java), [OutboxEventEntity.java](../../src/main/java/com/example/checkout/checkout/OutboxEventEntity.java), and [CheckoutFlowIntegrationTests.java](../../src/test/java/com/example/checkout/CheckoutFlowIntegrationTests.java).
6. The scheduled outbox publisher locks one pending event with `SKIP LOCKED`, waits for Kafka acknowledgement, then records it as published. Failed sends remain pending. A crash after Kafka acknowledgement but before the PostgreSQL update can produce a duplicate, so the downstream Order consumer must deduplicate by `eventId`. See [OutboxEventPublisher.java](../../src/main/java/com/example/checkout/checkout/OutboxEventPublisher.java) and [OutboxPollingJob.java](../../src/main/java/com/example/checkout/checkout/OutboxPollingJob.java).
7. `ApiExceptionHandler` maps application and validation errors to JSON; the authentication entry point writes a generic JSON 401. See [ApiExceptionHandler.java](../../src/main/java/com/example/checkout/api/ApiExceptionHandler.java) and [JsonAuthenticationEntryPoint.java](../../src/main/java/com/example/checkout/security/JsonAuthenticationEntryPoint.java).

## 3) Layer/Module Responsibilities

| Layer or module | Owns | Must not own | Evidence |
|-----------------|------|--------------|----------|
| Controllers | HTTP routes, extracting authenticated user ID, request/response binding | Business persistence workflows, as those are implemented in service classes | [CartController.java](../../src/main/java/com/example/checkout/cart/CartController.java), [CheckoutController.java](../../src/main/java/com/example/checkout/checkout/CheckoutController.java) |
| Services | Registration/login, cart behavior, checkout state transition and transactional orchestration | HTTP serialization details | [AuthService.java](../../src/main/java/com/example/checkout/auth/AuthService.java), [CheckoutService.java](../../src/main/java/com/example/checkout/checkout/CheckoutService.java) |
| Repositories/entities | JPA persistence and data queries/locks | HTTP request handling | [UserRepository.java](../../src/main/java/com/example/checkout/persistence/UserRepository.java), [CartRepository.java](../../src/main/java/com/example/checkout/cart/CartRepository.java) |
| Security | Stateless filter chain, BCrypt encoder, JWT signing/validation | Feature data mutation | [SecurityConfiguration.java](../../src/main/java/com/example/checkout/security/SecurityConfiguration.java), [JwtConfiguration.java](../../src/main/java/com/example/checkout/security/JwtConfiguration.java) |
| Flyway migration | SQL schema creation and constraints | Runtime request logic | [V1__create_checkout_schema.sql](../../src/main/resources/db/migration/V1__create_checkout_schema.sql) |

## 4) Reused Patterns

| Pattern | Where found | Why it exists |
|---------|-------------|---------------|
| Constructor dependency injection | Controllers and services | Dependencies are supplied by Spring and held as final fields. |
| Repository abstraction | `UserRepository`, `CartRepository`, checkout repositories | Services perform persistence through Spring Data interfaces. |
| DTO/record boundary | Request, response, and view records | HTTP representations are separate from persistence entities. |
| Transactional service methods | Auth, cart, and checkout services | Database operations that form one use-case are scoped to a transaction. |
| Pessimistic row locking | User and cart repositories | Serializes selected concurrent cart/checkout operations at the database row level. |
| Transactional outbox | `CheckoutService`, `OutboxEventEntity`, `OutboxEventPublisher` | Stores the event with checkout state and publishes it asynchronously to Kafka. |

## 5) Known Architectural Risks

- The publisher provides at-least-once delivery but has no metrics or alerting configured. Kafka security and topic provisioning are deployment responsibilities. Evidence: [OutboxEventPublisher.java](../../src/main/java/com/example/checkout/checkout/OutboxEventPublisher.java), [application.properties](../../src/main/resources/application.properties), and [compose.yaml](../../compose.yaml).
- [TODO] No deployment topology, availability target, or production observability design is defined in the repository. The current deployment files describe local Compose only: [compose.yaml](../../compose.yaml), [HELP.md](../../HELP.md).

## 6) Evidence

- [CheckoutApplication.java](../../src/main/java/com/example/checkout/CheckoutApplication.java)
- [SecurityConfiguration.java](../../src/main/java/com/example/checkout/security/SecurityConfiguration.java)
- [CartService.java](../../src/main/java/com/example/checkout/cart/CartService.java)
- [CheckoutService.java](../../src/main/java/com/example/checkout/checkout/CheckoutService.java)
- [V1__create_checkout_schema.sql](../../src/main/resources/db/migration/V1__create_checkout_schema.sql)
