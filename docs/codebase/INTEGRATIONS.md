# External Integrations

## Summary

The only configured runtime service dependency is PostgreSQL. JWTs are issued and validated inside the application using an environment-provided HS256 secret. No Catalog, Order, Inventory, Payment, Notification, Kafka, or gRPC integration is configured; the plans explicitly defer them.

## 1) Integration Inventory

| System | Type | Purpose | Auth model | Criticality | Evidence |
|--------|------|---------|------------|-------------|----------|
| PostgreSQL 17 | Database | Users, carts, checkout sessions/items, and outbox persistence | Database user/password from Compose environment | High | [compose.yaml](../../compose.yaml), [application.properties](../../src/main/resources/application.properties), [V1__create_checkout_schema.sql](../../src/main/resources/db/migration/V1__create_checkout_schema.sql) |
| Local JWT issuer/validator | In-process security capability | Authenticate protected API requests | HS256 signing key from `JWT_SECRET`; issuer and expiry validation | High | [JwtConfiguration.java](../../src/main/java/com/example/checkout/security/JwtConfiguration.java), [JwtTokenService.java](../../src/main/java/com/example/checkout/security/JwtTokenService.java) |
| Docker Compose | Local orchestration | Starts Checkout and PostgreSQL for local use | `.env` values passed to containers | Medium (local runtime) | [compose.yaml](../../compose.yaml), [HELP.md](../../HELP.md) |

No outbound API client or messaging dependency is declared in [pom.xml](../../pom.xml). The plans explicitly exclude external service connections and event delivery in this version. [TODO] Confirm whether any integration is supplied outside this repository/runtime.

## 2) Data Stores

| Store | Role | Access layer | Key risk | Evidence |
|-------|------|--------------|----------|----------|
| PostgreSQL | Persistent application data and transactional outbox | Spring Data JPA repositories; Flyway-managed SQL schema | App configuration must match the database URL/credentials and migration schema | [UserRepository.java](../../src/main/java/com/example/checkout/persistence/UserRepository.java), [CheckoutSessionRepository.java](../../src/main/java/com/example/checkout/checkout/CheckoutSessionRepository.java), [V1__create_checkout_schema.sql](../../src/main/resources/db/migration/V1__create_checkout_schema.sql) |
| No cache or external queue configured | None in current runtime | None | [TODO] Revisit only if a concrete requirement is added | [pom.xml](../../pom.xml), [compose.yaml](../../compose.yaml) |

## 3) Secrets and Credentials Handling

- Application credentials are read from environment variables: `DB_PASSWORD` and `JWT_SECRET`; `DB_URL` and `DB_USERNAME` are also required by the datasource configuration.
- Compose passes secret values from `.env`; `.env` is listed in [`.gitignore`](../../.gitignore). [`.env.example`](../../.env.example) contains placeholders, not actual credentials.
- JWT key length is validated at startup and must be at least 32 UTF-8 bytes. See [JwtConfiguration.java](../../src/main/java/com/example/checkout/security/JwtConfiguration.java).
- No secrets manager or rotation procedure is configured. [TODO] Define production secret provisioning and rotation outside this local setup.

## 4) Reliability and Failure Behavior

- Retry/backoff for external calls: None configured; no external calls are declared.
- Checkout retry behavior: repeated submission for the same owner/cart returns the existing session; it does not persist another event. See [CheckoutService.java](../../src/main/java/com/example/checkout/checkout/CheckoutService.java).
- Database timeouts/retry policy: [TODO] No application-specific values were found in [application.properties](../../src/main/resources/application.properties).
- Compose waits for the PostgreSQL health check before starting Checkout. PostgreSQL uses a named volume and `restart: unless-stopped`. See [compose.yaml](../../compose.yaml).
- Circuit breaker/fallback behavior: None configured.

## 5) Observability for Integrations

- The Compose PostgreSQL health check uses `pg_isready`; no equivalent application health check is configured in Compose.
- No Actuator, metrics, tracing, or APM dependency/configuration is present in [pom.xml](../../pom.xml).
- [TODO] Define production health/readiness, metrics, tracing, and database failure alerting requirements.

## 6) Evidence

- [pom.xml](../../pom.xml)
- [compose.yaml](../../compose.yaml)
- [application.properties](../../src/main/resources/application.properties)
- [JwtConfiguration.java](../../src/main/java/com/example/checkout/security/JwtConfiguration.java)
- [CheckoutService.java](../../src/main/java/com/example/checkout/checkout/CheckoutService.java)
