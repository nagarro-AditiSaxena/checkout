# Checkout Service

A Spring Boot microservice that lets authenticated users manage a shopping cart, submit it as a checkout, and publish an `OrderRequested` event to Kafka using the transactional outbox pattern.

- To run it on your machine, see **[SETUP.md](SETUP.md)**.
- For a shorter operations cheat sheet, see [HELP.md](HELP.md).

## Table of contents

1. [Overview](#overview)
2. [Technology stack](#technology-stack)
3. [Architecture and project structure](#architecture-and-project-structure)
4. [Checkout workflow](#checkout-workflow)
5. [Kafka integration](#kafka-integration)
6. [Transactional outbox pattern](#transactional-outbox-pattern)
7. [Kafka producer reliability](#kafka-producer-reliability)
8. [Database schema and migrations](#database-schema-and-migrations)
9. [API reference](#api-reference)
10. [Configuration](#configuration)
11. [Running the automated tests](#running-the-automated-tests)
12. [Implementation scope and limitations](#implementation-scope-and-limitations)
13. [Other documentation](#other-documentation)

## Overview

Checkout does the following:

- Registers users and logs them in. It issues short-lived JWT access tokens.
- Keeps one **active cart** per user, with SKU and quantity lines.
- Submits a cart as an immutable **checkout session** (a snapshot of SKUs and quantities).
- Writes an `OrderRequested` outbox row in the same database transaction as the checkout session.
- Publishes outbox rows to the Kafka topic `checkout-events` in the background. Failed publishes are retried with exponential backoff.

Checkout does **not** check or reserve inventory, take payment, or create an order. It only announces that an order was requested. Another service (not part of this repository) is expected to consume the event.

## Technology stack

| Area | Technology |
| --- | --- |
| Language / runtime | Java 21 |
| Framework | Spring Boot 4.2.0 (Web MVC, Data JPA, Validation, Security) |
| Authentication | JWT (HS256) through the Spring OAuth2 resource server and Nimbus; BCrypt password hashing |
| Database | PostgreSQL 17 (`postgres:17-alpine` in Compose) |
| Migrations | Flyway (`spring-boot-starter-flyway`, `flyway-database-postgresql`) |
| Messaging | Apache Kafka (`apache/kafka:4.1.1`, single node in KRaft mode) through Spring for Apache Kafka |
| Serialization | `StringSerializer` for keys, `JacksonJsonSerializer` for values (Jackson 3) |
| Build | Maven (Maven Wrapper `mvnw` / `mvnw.cmd` included) |
| Containers | Docker and Docker Compose (multi-stage `Dockerfile`, non-root runtime user) |
| Tests | JUnit 5, Mockito, Spring Boot Test, Testcontainers (PostgreSQL) |

## Architecture and project structure

```mermaid
flowchart LR
    Client -->|REST + JWT| Checkout
    subgraph Checkout service
        Checkout[Controllers and services]
        Job[OutboxPollingJob]
    end
    Checkout -->|one transaction| PG[(PostgreSQL)]
    Job -->|claims due rows| PG
    Job -->|OrderRequested| Kafka[[Kafka: checkout-events]]
    Kafka -.->|future consumer, not in this repo| Order[Order service]
```

```text
.
├── compose.yaml                      # checkout, postgres, kafka
├── Dockerfile                        # multi-stage build, Java 21 JRE runtime
├── .env.example                      # template for the local .env file
├── pom.xml
├── HELP.md                           # operations cheat sheet
├── SETUP.md                          # developer setup guide
├── docs/
│   ├── openapi/checkout.yaml         # OpenAPI description of the implemented routes
│   ├── codebase/                     # codebase analysis notes
│   └── kafka-producer-reliability-plan.md
├── postman/checkout-local.postman_collection.json
└── src/
    ├── main/
    │   ├── java/com/example/checkout/
    │   │   ├── CheckoutApplication.java   # entry point, Clock bean
    │   │   ├── api/                       # ApiError, ApiException, global exception handler
    │   │   ├── auth/                      # register / login / current user
    │   │   ├── cart/                      # active cart, cart history
    │   │   ├── checkout/                  # checkout sessions, outbox entity, publisher, polling job
    │   │   ├── persistence/               # user entity and repository
    │   │   └── security/                  # Spring Security config, JWT encoder/decoder
    │   └── resources/
    │       ├── application.properties
    │       └── db/migration/              # V1__create_checkout_schema.sql, V2__outbox_retry.sql
    └── test/java/com/example/checkout/    # unit and Testcontainers tests
```

## Checkout workflow

1. **Register or log in.** `POST /api/auth/register` or `POST /api/auth/login` returns an `accessToken` (default lifetime 900 seconds). All other endpoints need `Authorization: Bearer <accessToken>`.
2. **Build a cart.** `PUT /api/cart/items/{sku}` sets a quantity. The first change creates the user's single `ACTIVE` cart. Use the increment, decrement and delete endpoints to adjust it.
3. **Submit the checkout.** `POST /api/checkouts` with the `cartId`. In one database transaction, `CheckoutService.submit`:
   - locks the user and the cart, and checks that the cart belongs to the caller;
   - returns the existing checkout session if this cart was already submitted. Retrying a submit is therefore idempotent;
   - rejects an empty cart (`409 empty_cart`);
   - creates a `checkout_sessions` row with status `SUBMITTED` and copies the cart lines to `checkout_items`;
   - marks the cart `SUBMITTED`;
   - inserts a `PENDING` `outbox_events` row with the `OrderRequested` payload.
4. **Publish in the background.** `OutboxPollingJob` picks up due `PENDING` rows and sends them to Kafka (see below).
5. **Read the result.** `GET /api/checkouts/{id}` returns the session. After a submit, `GET /api/cart` returns an `EMPTY` cart until a new item is added, which creates a new active cart.

If any part of step 3 fails, the whole transaction rolls back. The session, the cart status change and the outbox row are all rolled back together.

## Kafka integration

| Item | Value (from the code) |
| --- | --- |
| Topic | `checkout-events` (`CHECKOUT_KAFKA_TOPIC`) |
| Message key | `checkoutSessionId` (string) |
| Event type / version | `OrderRequested`, `schemaVersion` 1 |
| Value format | JSON, Spring type headers disabled (`spring.json.add.type.headers=false`) |
| Producer | `acks=all`, `enable.idempotence=true` |
| Topic creation | Not created explicitly by the application. The Compose broker uses `KAFKA_NUM_PARTITIONS: 3` and creates the topic when it is first used. |

Example message value:

```json
{
  "eventId": "91140418-148c-46c1-ada7-5981c68f3637",
  "eventType": "OrderRequested",
  "schemaVersion": 1,
  "occurredAt": "2026-12-09T13:11:22.517587833Z",
  "checkoutSessionId": "6e868253-e1ba-4048-9539-b597eebdd7a3",
  "customerId": "a9baf864-d9f5-46fd-b57b-e95ccdc7afa9",
  "items": [{ "sku": "SKU-123", "quantity": 3 }]
}
```

Delivery is **at-least-once**. A consumer must deduplicate by `eventId` and accept only one order per `checkoutSessionId`.

## Transactional outbox pattern

Writing to the database and sending to Kafka cannot be one atomic operation. If Checkout saved the session and then the Kafka send failed, the order would be lost. If it sent first and then the commit failed, a ghost event would exist. The outbox pattern avoids both:

1. The event is stored in `outbox_events` **in the same transaction** as the checkout data, so both exist or neither does.
2. A separate poller publishes stored events to Kafka and marks them `PUBLISHED`.
3. Kafka being down does not make checkout fail. Events wait in the table and are sent when Kafka is back.

The cost is that delivery is at-least-once. If Kafka accepts a message but Checkout stops before it records that in PostgreSQL, the event is sent again later.

## Kafka producer reliability

Relevant classes: `OutboxPollingJob`, `OutboxEventPublisher`, `OutboxEventEntity`, `OutboxEventRepository`.

### Event statuses

| Status | Meaning |
| --- | --- |
| `PENDING` | Waiting to be sent, or scheduled for another attempt at `next_attempt_at`. |
| `PUBLISHED` | Kafka acknowledged the send. `published_at` is set. |
| `FAILED` | Gave up (non-retriable error or maximum attempts reached). Never retried automatically. |

### Polling and claiming

- `OutboxPollingJob.publishPendingEvents()` runs with a fixed delay of `1000` ms (`OUTBOX_POLL_INTERVAL_MS`). Setting `OUTBOX_PUBLISHER_ENABLED=false` turns the job off.
- Each run processes up to `100` events (`OUTBOX_BATCH_SIZE`), one at a time.
- `OutboxEventPublisher.publishNext()` runs in its own transaction. It claims the oldest **due** row (`status = 'PENDING'` and `next_attempt_at <= now`) with `FOR UPDATE SKIP LOCKED`. Several Checkout instances can run side by side without sending the same row at the same time.
- A row that is waiting for its next attempt is not claimed, so it does not block other events.

### Producer and send timeouts

| Setting | Default | Notes |
| --- | --- | --- |
| `acks` | `all` | Fixed in `application.properties`. |
| `enable.idempotence` | `true` | Fixed in `application.properties`. |
| `request.timeout.ms` | 5000 | `KAFKA_PRODUCER_REQUEST_TIMEOUT_MS` |
| `delivery.timeout.ms` | 10000 | `KAFKA_PRODUCER_DELIVERY_TIMEOUT_MS` |
| `max.block.ms` | 3000 | `KAFKA_PRODUCER_MAX_BLOCK_MS` |
| `retry.backoff.ms` / `retry.backoff.max.ms` | 200 / 2000 | `KAFKA_PRODUCER_RETRY_BACKOFF_MS` / `KAFKA_PRODUCER_RETRY_BACKOFF_MAX_MS` |
| Application send timeout | 12000 | `OUTBOX_SEND_TIMEOUT_MS` |

The application send timeout is deliberately larger than `delivery.timeout.ms`. This way the producer finishes (success or failure) before Checkout gives up, which avoids treating a send as failed when it later succeeds.

### Retry with exponential backoff

When a send fails with a retriable error, the publisher increments `attempts`, stores `last_attempt_at` and `last_error`, and sets `next_attempt_at`. The row stays `PENDING`. The failure is saved (committed), not rolled back.

| Setting | Default | Environment variable |
| --- | --- | --- |
| Initial backoff | 1000 ms | `OUTBOX_RETRY_INITIAL_BACKOFF_MS` |
| Maximum backoff | 300000 ms (300 s) | `OUTBOX_RETRY_MAX_BACKOFF_MS` |
| Maximum attempts | 15 | `OUTBOX_RETRY_MAX_ATTEMPTS` |
| Consecutive failures before a batch stops | 3 | `OUTBOX_RETRY_MAX_CONSECUTIVE_FAILURES` |

The delay after the *n*th failed attempt is `initial × 2^(n-1)`, multiplied by a random factor of ±20% (jitter), and limited to the maximum backoff. With the defaults the delays are about 1, 2, 4, 8, 16, 32, 64, 128 and 256 seconds, then 300 seconds.

### Maximum attempts

`attempts` counts every attempt, including the current one. When a retriable failure happens on the 15th attempt (`OUTBOX_RETRY_MAX_ATTEMPTS`), the row becomes `FAILED` instead of being rescheduled.

### Retriable and non-retriable errors

| Error | Result |
| --- | --- |
| Timeout waiting for the send result, broker unavailable, other retriable Kafka errors, unexpected errors thrown while sending | **Retriable.** Rescheduled with backoff. |
| `SerializationException`, or a Kafka `ApiException` that is not a `RetriableException` (for example `RecordTooLargeException`) | **Non-retriable.** Row becomes `FAILED` immediately. |
| Thread interrupted while waiting | The interrupt flag is restored, no attempt is recorded, and the transaction rolls back. The row is retried later. |

Unknown errors are treated as retriable on purpose. If a systemic fault (such as a misconfigured producer) marked every event `FAILED` straight away, all events would need manual replay. Instead those events stop at the attempt limit.

### Batch behavior

- A retry being scheduled does not stop the batch from continuing with other due rows, up to the consecutive-failure limit.
- After **3 consecutive retriable failures** (including an attempt-limit failure), the batch stops and waits for the next poll. This avoids hammering an unavailable broker.
- A successful publish resets the counter.
- A non-retriable failure marks that row `FAILED` and the batch continues.
- An unexpected exception (for example a database error) ends the current batch and is logged. The next poll tries again.

### Manual replay of `FAILED` events

Fix the cause first, then reset the rows. SQL is in [HELP.md](HELP.md) and [SETUP.md](SETUP.md#manual-replay-of-failed-events). A replay can produce a duplicate on the topic, so consumers must deduplicate by `eventId`.

## Database schema and migrations

Flyway runs at startup (`spring.flyway.enabled=true`). Hibernate only validates the schema (`spring.jpa.hibernate.ddl-auto=validate`).

### V1 – `V1__create_checkout_schema.sql`

| Table | Purpose |
| --- | --- |
| `users` | `id`, unique normalized `email`, `password_hash`, `created_at` |
| `carts` | `user_id`, `status` (`ACTIVE` or `SUBMITTED`). A unique partial index allows only one `ACTIVE` cart per user. |
| `cart_items` | `cart_id`, `sku`, `quantity` (> 0). Unique per cart and SKU. |
| `checkout_sessions` | `user_id`, `source_cart_id` (unique), `status` (`SUBMITTED`). One session per cart. |
| `checkout_items` | Snapshot of SKU and quantity per session |
| `outbox_events` | `event_id`, `event_type`, `schema_version`, `checkout_session_id`, `payload` (JSONB), `occurred_at`, `created_at`, `status` (`PENDING` / `PUBLISHED`), `published_at` |

### V2 – `V2__outbox_retry.sql`

Adds retry support to `outbox_events`:

- columns `attempts` (default 0), `next_attempt_at` (default now), `last_attempt_at`, `last_error` (up to 1000 characters);
- check `attempts >= 0`;
- allows status `FAILED` (`PENDING`, `PUBLISHED`, `FAILED`);
- `published_at` is required if and only if the status is `PUBLISHED`;
- partial index `outbox_events_pending_due_idx (next_attempt_at, created_at) WHERE status = 'PENDING'` for the due-row query.

V1 is not modified. Rows created before V2 get `next_attempt_at` set to the time of the migration, so they are due immediately.

## API reference

Base URL: `http://localhost:8081` (host port is `CHECKOUT_PORT`, default `8081`).
`/api/auth/register` and `/api/auth/login` are public. Every other route needs `Authorization: Bearer <accessToken>`.
Without a valid token the response is `401` with `{"code":"unauthorized","message":"Authentication is required or the token is invalid."}`.

| Method | Path | Request body | Success |
| --- | --- | --- | --- |
| POST | `/api/auth/register` | `{"email","password"}` | `201` AuthResponse |
| POST | `/api/auth/login` | `{"email","password"}` | `200` AuthResponse |
| GET | `/api/auth/me` | – | `200` `{"id","email"}` |
| GET | `/api/cart` | – | `200` CartView (status `EMPTY`, `id` null when there is no active cart) |
| PUT | `/api/cart/items/{sku}` | `{"quantity": <integer > 0>}` | `200` CartView |
| POST | `/api/cart/items/{sku}/increment` | – | `200` CartView (adds the item with quantity 1 if missing) |
| POST | `/api/cart/items/{sku}/decrement` | – | `200` CartView (removes the item at quantity 1) |
| DELETE | `/api/cart/items/{sku}` | – | `204` |
| DELETE | `/api/cart/items` | – | `204` (clears the active cart) |
| GET | `/api/carts?page=0&size=20` | – | `200` CartPageView (`size` 1–100) |
| GET | `/api/carts/{cartId}` | – | `200` CartView |
| POST | `/api/checkouts` | `{"cartId": "<uuid>"}` | `200` CheckoutView |
| GET | `/api/checkouts/{id}` | – | `200` CheckoutView |

Response shapes:

```text
AuthResponse  { user: {id, email}, accessToken, tokenType: "Bearer", expiresInSeconds }
CartView      { id, status: ACTIVE | SUBMITTED | EMPTY, items: [{sku, quantity}] }
CartPageView  { carts: [CartView], page, size, totalElements, totalPages }
CheckoutView  { id, sourceCartId, status: "SUBMITTED", createdAt, items: [{sku, quantity}] }
```

Validation and rules:

- `email` must be a valid address, at most 254 characters. It is trimmed and lowercased.
- `password` must be at least 12 characters and at most 72 bytes in UTF-8.
- `sku` is trimmed and must be 1–100 characters.

Errors use the shape `{"code": "...", "message": "..."}`:

| HTTP | `code` | When |
| --- | --- | --- |
| 400 | `invalid_request` | A request body field failed validation |
| 400 | `invalid_password`, `invalid_sku`, `invalid_quantity`, `invalid_pagination` | Business-rule validation |
| 401 | `invalid_credentials` | Wrong email or password |
| 401 | `unauthorized` | Missing or invalid token |
| 404 | `user_not_found`, `cart_not_found`, `checkout_not_found` | Resource missing, or it belongs to another user |
| 409 | `email_already_registered` | Duplicate registration |
| 409 | `empty_cart`, `cart_not_active` | Cart cannot be submitted |

Ready-to-run `curl` examples are in [SETUP.md](SETUP.md#10-try-the-api). A Postman collection is in `postman/`, and an OpenAPI description is in `docs/openapi/checkout.yaml`.

## Configuration

Settings are read from environment variables (see `src/main/resources/application.properties`). The full list with explanations is in [SETUP.md](SETUP.md#5-environment-variables).

Under Docker Compose, only these variables reach the Checkout container: `DB_PASSWORD`, `JWT_SECRET`, `JWT_ISSUER`, `JWT_ACCESS_TOKEN_TTL_SECONDS` (from `.env`), plus fixed values for the database URL and user, Kafka address and topic. The `OUTBOX_*` and `KAFKA_PRODUCER_*` tuning variables use the defaults above unless you add them to the `checkout` service `environment:` block in `compose.yaml`.

## Running the automated tests

```bash
./mvnw test          # macOS / Linux / WSL
.\mvnw.cmd test      # Windows PowerShell
```

Requires a JDK 21 or later (`JAVA_HOME` set). Latest local run without Docker: 42 tests run, 0 failures, 3 skipped.

| Test class | Type | What it covers |
| --- | --- | --- |
| `AuthServiceTests` | Unit | Registration and login rules |
| `CartServiceTests` | Unit | Cart operations and pagination |
| `CheckoutServiceTests` | Unit | Checkout submission rules |
| `JwtTokenServiceTests` | Unit | Token creation |
| `OutboxEventPublisherTests` | Unit (mocked Kafka and repository) | Publishing, backoff range and cap, retry scheduling, maximum attempts, non-retriable errors, interruption, nothing due |
| `OutboxPollingJobTests` | Unit | Stops after 3 consecutive retriable failures, continues after `FAILED`, counter reset, batch size, unexpected exceptions |
| `DatabaseMigrationTests` | Testcontainers | Flyway creates the tables and the active-cart index |
| `CheckoutFlowIntegrationTests` | Testcontainers | Checkout stores a JSON outbox event, retry returns the same session, rollback removes session and event |

The two Testcontainers classes start a PostgreSQL container and are **skipped automatically when Docker is not available**. The V2 columns and the due-only claim query are not covered by a database-backed test.

## Implementation scope and limitations

Implemented:

- Registration, login and JWT authentication.
- Cart management and cart history.
- Checkout submission with an idempotent retry.
- Transactional outbox, Kafka producer, retry with backoff, `FAILED` status.

Not implemented (future work):

- **REST and gRPC integrations** with other services (for example inventory checks, which `docs/openapi/inventory-proposed.yaml` only proposes). Checkout makes no outbound HTTP or gRPC calls.
- **Order service and Kafka consumer.** No consumer code, consumer retry or dead-letter handling exists in this repository.
- **Automatic replay of `FAILED` events.** Replay is a manual SQL step.
- **Inventory, pricing, payment.** Checkout stores only SKU and quantity.
- **Kafka topic management.** The topic is auto-created by the local broker.

Known limitations:

- Delivery is at-least-once, so duplicates are possible and consumers must be idempotent.
- The local Kafka is a single node without authentication or TLS. Use an externally managed broker for production (`KAFKA_BOOTSTRAP_SERVERS`).
- PostgreSQL and Kafka ports are not published to the host by `compose.yaml`; only the Checkout port is.
- A claimed row is locked while the send is in progress (up to `OUTBOX_SEND_TIMEOUT_MS`).
- Events can be published out of creation order when an earlier row is waiting for a retry. This is acceptable for the current design: there is one event per checkout session.
- Only `OrderRequested` events are published; rows of other event types are never claimed.

## Other documentation

| File | Content |
| --- | --- |
| [SETUP.md](SETUP.md) | Step-by-step developer setup, verification and troubleshooting |
| [HELP.md](HELP.md) | Short operations notes and replay SQL |
| `docs/openapi/checkout.yaml` | OpenAPI description of the implemented routes |
| `docs/kafka-producer-reliability-plan.md` | Design notes for the producer reliability work |
| `docs/codebase/` | Codebase analysis notes (may predate recent changes) |
| `postman/checkout-local.postman_collection.json` | Postman collection for local testing |
