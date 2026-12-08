# Technology Stack

## Summary

Checkout is a Java 21 Spring Boot 4.2.0 service built with Maven. It uses PostgreSQL, Spring Data JPA, Flyway, stateless JWT authentication, and Spring Kafka for outgoing `OrderRequested` events. Docker Compose runs the service, PostgreSQL, and a local Kafka broker.

## 1) Runtime Summary

| Area | Value | Evidence |
|------|-------|----------|
| Primary language | Java | [pom.xml](../../pom.xml), [CheckoutApplication.java](../../src/main/java/com/example/checkout/CheckoutApplication.java) |
| Runtime + version | Java 21; Spring Boot 4.2.0 | [pom.xml](../../pom.xml), [Dockerfile](../../Dockerfile) |
| Package manager | Maven Wrapper; Maven 3.10.2 distribution | [maven-wrapper.properties](../../.mvn/wrapper/maven-wrapper.properties) |
| Module/build system | Maven; Spring Boot Maven plugin | [pom.xml](../../pom.xml) |

## 2) Production Frameworks and Dependencies

| Dependency | Version | Role in system | Evidence |
|------------|---------|----------------|----------|
| Spring Boot Web MVC, Jackson | 4.2.0 parent-managed | HTTP API and JSON serialization | [pom.xml](../../pom.xml) |
| Spring Data JPA | 4.2.0 parent-managed | ORM and repository access | [pom.xml](../../pom.xml), [UserRepository.java](../../src/main/java/com/example/checkout/persistence/UserRepository.java) |
| Spring Security and OAuth2 Resource Server | 4.2.0 parent-managed | Stateless security and JWT validation | [pom.xml](../../pom.xml), [SecurityConfiguration.java](../../src/main/java/com/example/checkout/security/SecurityConfiguration.java) |
| Spring Validation | 4.2.0 parent-managed | Request DTO validation | [pom.xml](../../pom.xml), [RegisterRequest.java](../../src/main/java/com/example/checkout/auth/RegisterRequest.java) |
| Spring Kafka | 4.2.0 parent-managed | Publish versioned outbox events to Kafka | [pom.xml](../../pom.xml), [OutboxEventPublisher.java](../../src/main/java/com/example/checkout/checkout/OutboxEventPublisher.java) |
| PostgreSQL JDBC driver | Version managed by Spring Boot parent | Runtime database driver | [pom.xml](../../pom.xml) |
| Spring Boot Flyway starter and Flyway PostgreSQL support | 4.2.0 parent-managed / parent-managed | Versioned schema migrations | [pom.xml](../../pom.xml), [V1__create_checkout_schema.sql](../../src/main/resources/db/migration/V1__create_checkout_schema.sql) |

The POM does not pin the resolved versions of individual managed libraries. [TODO] Record effective dependency versions if the exact resolved library matrix is needed.

## 3) Development Toolchain

| Tool | Purpose | Evidence |
|------|---------|----------|
| Maven Wrapper 3.3.4, Maven 3.10.2 | Build and test | [maven-wrapper.properties](../../.mvn/wrapper/maven-wrapper.properties), [pom.xml](../../pom.xml) |
| JUnit Jupiter and Mockito | Unit/service tests | [AuthServiceTests.java](../../src/test/java/com/example/checkout/auth/AuthServiceTests.java), [CartServiceTests.java](../../src/test/java/com/example/checkout/cart/CartServiceTests.java) |
| Testcontainers 1.21.4 | PostgreSQL integration and migration tests | [pom.xml](../../pom.xml), [CheckoutFlowIntegrationTests.java](../../src/test/java/com/example/checkout/CheckoutFlowIntegrationTests.java) |
| Spring Boot DevTools | Optional local runtime support | [pom.xml](../../pom.xml) |
| Docker Compose | Local service, database, and Kafka orchestration | [compose.yaml](../../compose.yaml), [HELP.md](../../HELP.md) |

No formatter, linter, or CI pipeline configuration was detected. [TODO] Add or document these if required by the project.

## 4) Key Commands

```text
mvnw.cmd test
mvnw.cmd package
docker compose config
docker compose up --build -d
```

The documented Windows test command is `mvnw.cmd test`; the project also documents `./mvnw test` for macOS/Linux. See [HELP.md](../../HELP.md).

## 5) Environment and Config

- Main config: [application.properties](../../src/main/resources/application.properties), [compose.yaml](../../compose.yaml), [`.env.example`](../../.env.example), and [`.vscode/launch.json`](../../.vscode/launch.json).
- Required by the application: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, and `JWT_SECRET`.
- Optional application values: `JWT_ISSUER` defaults to `https://checkout.local`; `JWT_ACCESS_TOKEN_TTL_SECONDS` defaults to `900`.
- Compose obtains `DB_PASSWORD` and `JWT_SECRET` from `.env`; it supplies `DB_URL` and `DB_USERNAME` to the app container. `CHECKOUT_PORT` defaults to `8081`.
- Kafka uses `KAFKA_BOOTSTRAP_SERVERS` (default `localhost:9092` outside Compose); Compose sets it to `kafka:9092`. `CHECKOUT_KAFKA_TOPIC` defaults to `checkout-events`.
- Runtime constraints: Java 21, PostgreSQL 17, app port 8081 in-container. Compose publishes the app port but does not publish PostgreSQL to the host. See [Dockerfile](../../Dockerfile) and [compose.yaml](../../compose.yaml).

## 6) Evidence

- [pom.xml](../../pom.xml)
- [maven-wrapper.properties](../../.mvn/wrapper/maven-wrapper.properties)
- [application.properties](../../src/main/resources/application.properties)
- [compose.yaml](../../compose.yaml)
- [Dockerfile](../../Dockerfile)
