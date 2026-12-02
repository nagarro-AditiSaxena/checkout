# Checkout Microservice — Implementation Plan

**Status:** Proposed for review  
**Owner:** Checkout service  
**Stack:** Spring Boot 4.2.0, Java 21, PostgreSQL  
**Local containers:** Checkout and PostgreSQL only

## Summary

Build one Checkout service with user registration/login, JWT authentication, customer carts, and local checkout sessions. Save data in PostgreSQL. Define Checkout-owned events and persist them in an outbox so they can be sent later.

Do not connect to Kafka, gRPC, Catalog, Order, Inventory, Payment, or Notification in this phase. Checkout owns its event meaning and payload. The future messaging platform owns event routing.

## Scope

**Included:**
- Email/password registration and login.
- JWT-protected customer identity, cart, and checkout APIs.
- PostgreSQL persistence and Flyway migrations.
- Cart submission into a local Checkout session.
- Versioned Checkout event contract and transactional outbox.
- Automated tests and Docker setup.

**Not included:**
- Calls to or implementation of other services.
- Kafka/gRPC runtime, event consumers, topics, retries, or delivery workers.
- Product or price lookup, stock reservation, shipping, order creation, payments, or notifications.
- Refresh tokens, user roles, account recovery, or cloud deployment.

A Checkout session is not an Order. Submission records Checkout state only. It does not reserve stock, authorize payment, or place an order. Cart items contain SKU and quantity only. Client-supplied prices are not trusted.

V1 does not collect shipping addresses or extra customer profile data. Add those only when a real checkout requirement and data owner are defined.

## Service and database boundaries

- Use a layered flow: HTTP controller → application service → repository → PostgreSQL.
- Controllers use request/response DTOs. Do not expose persistence entities.
- The authenticated user ID comes from the verified JWT, never from a caller-supplied user ID.
- Compose runs one PostgreSQL server and one dedicated Checkout database/user.
- A PostgreSQL server may host other services' databases later. Each service must have its own database and credentials. Do not let another service read or write Checkout tables. No other service is added to this Compose setup now.
- Use Flyway for schema changes. Hibernate validates the schema; it does not update it automatically.

## API proposal

All routes except registration and login require `Authorization: Bearer <token>`.

| Method and path | Behavior |
|---|---|
| `POST /api/auth/register` | Validate email/password, create the user, return a safe user view and access token. Duplicate normalized email returns conflict. |
| `POST /api/auth/login` | Verify credentials and return a safe user view and access token. Invalid credentials return a generic unauthorized response. |
| `GET /api/auth/me` | Return the authenticated user's safe profile. |
| `GET /api/cart` | Return the authenticated user's active cart, or an empty representation if none exists. Do not create a database row on read. |
| `PUT /api/cart/items/{sku}` | Add an item or set its quantity. Quantity must be positive. |
| `DELETE /api/cart/items/{sku}` | Remove an item from the authenticated user's cart. |
| `POST /api/checkouts` | Request body: `{"cartId":"<cart-uuid>"}`. Submit that non-empty active cart only if it belongs to the authenticated user. Reuse the same `cartId` on retry to receive the same session. |
| `GET /api/checkouts/{id}` | Return the checkout session only to its owner. Do not reveal another user's session. |

Use consistent error responses for invalid input, duplicate email, authentication failure, missing data, and invalid state. Checkout reads and writes are always scoped to the authenticated user.

## Data model and state rules

- **User:** UUID, normalized unique email, password hash, creation time.
- **Cart:** UUID, user ID, status, timestamps. Each user has at most one active cart.
- **Cart item:** cart ID, SKU, positive quantity. One row per SKU per cart.
- **Checkout session:** UUID, user ID, source cart ID, status, creation time. A source cart can produce only one checkout session.
- **Checkout item snapshot:** session ID, SKU, quantity. Captures what was submitted without copying another service's data.
- **Outbox event:** event ID, event type, schema version, aggregate/session ID, JSON payload, creation time, and publication status. V1 stores events as pending; it does not publish them.

Database safeguards:
- Unique constraint on normalized email.
- Foreign keys and unique `(cart_id, sku)` constraint.
- Positive-quantity check.
- PostgreSQL partial unique index on `cart.user_id` for rows with `status = 'ACTIVE'`.
- Unique constraint on `checkout_session.source_cart_id`.
- Useful indexes for owner-scoped cart and checkout lookups.

Serialize first-cart creation by locking the user's database row while checking for or creating an active cart. Keep the partial unique index as a final safeguard. Use a transaction to create a checkout session, snapshot its items, mark the cart submitted, and save its outbox event together.

### Checkout retry behavior

The client gets `cartId` from `GET /api/cart` and includes it in the `POST /api/checkouts` request body. The endpoint is idempotent for that cart: after the first successful submission, another request by that owner with the same `cartId` returns the existing checkout session. Lock the cart row before checking its state; a concurrent request waits, then reads and returns the session created by the first request. The unique source-cart constraint is a final safeguard. Test a retry after the first response is lost with the same `cartId` and two simultaneous submissions for that cart.

Cart state: `ACTIVE` → `SUBMITTED`. Checkout session state: `SUBMITTED`. Do not add `PAID`, `FULFILLED`, or `ORDERED`; those imply work outside Checkout. Create a new active cart on the customer's next cart write.

## Authentication and security

- Hash passwords with Spring Security BCrypt. Never store or return raw passwords.
- Validate email syntax/length and document password length limits compatible with BCrypt.
- Normalize email before lookup and storage. Handle database uniqueness conflicts; an existence check alone is not safe under concurrent registration.
- JWT subject is the stable user UUID. Include and validate issuer, issue time, and expiry. Keep expiry short and configurable.
- Load signing material from environment configuration. Fail startup if it is missing or weak. Never commit secrets or use a production default secret.
- Use stateless Spring Security. Do not log passwords, tokens, or signing keys. Return the same generic response for unknown email and wrong password.
- No refresh-token or role system in v1.

## Event and outbox design

Event name: `CheckoutSessionSubmitted`, version `1`. It records that Checkout created a local checkout session; it does not claim that an Order exists.

Payload: event ID, event type, schema version, UTC occurrence time, checkout ID, internal customer UUID, and SKU/quantity lines. Do not include email, passwords, JWTs, signing keys, or client-supplied prices.

Save the outbox row in the same PostgreSQL transaction as the checkout session and cart transition. If checkout rolls back, the event row rolls back too. This closes the gap where the application could save checkout and then stop before recording its event.

V1 defines and stores events only. There is no Kafka/gRPC connection, publisher, consumer, topic, retry worker, or delivery guarantee. Pending outbox rows remain available for a later transport adapter. Do not define inbound events until Checkout has a confirmed use-case and contract. Add delivery state, retries, and consumer deduplication when a transport is selected.

## Implementation phases

### 1. Foundation and persistence
1. Add Spring Data JPA, Spring Security, validation, PostgreSQL, Flyway, and Spring Boot-compatible JWT support to `pom.xml`.
2. Set the Maven compile target and container runtime to Java 21. This matches the installed JDK and keeps local and container runtimes aligned.
3. Configure the datasource, Flyway, JWT issuer/secret/expiry, and port through environment variables in `application.properties`.
4. Add entities, repositories, and Flyway migrations for users, carts, cart items, checkout sessions, snapshots, and outbox events.

### 2. Authentication
5. Implement registration and login with input validation, normalized email, BCrypt, JWT creation, and safe response DTOs.
6. Protect identity, cart, and checkout routes with stateless JWT verification. Permit only registration and login without authentication.
7. Add consistent API errors for validation, duplicate email, invalid credentials/token, missing records, and invalid state.

### 3. Cart and checkout
8. Implement owner-scoped cart read and item add/set/remove operations.
9. Create active carts on first write. Lock the user's row during get-or-create; enforce one active cart with the PostgreSQL partial unique index.
10. Implement checkout as one transaction: lock the cart row; check whether it is already submitted; return its existing session if so; otherwise validate the cart, create the session and item snapshot, mark the cart submitted, and save `CheckoutSessionSubmitted` to the outbox.
11. Return the existing session for a repeated submission of the same cart. Implement owner-only checkout retrieval.

### 4. Containers and setup
12. Add a multi-stage Java 21 Dockerfile with a non-root runtime user.
13. Add Compose with only Checkout and PostgreSQL, a PostgreSQL health check, a named data volume, and a dedicated Checkout database/user.
14. Add `.env.example`, ignore the real `.env` in `.gitignore`, and document startup, logs, stopping, and database reset. Do not include real credentials.

### 5. Tests and verification
15. Test registration/login, password hashing, JWT access control, validation, and generic login failure.
16. Test owner isolation, concurrent active-cart creation, checkout snapshot persistence, retry returning the same session, and duplicate concurrent submission.
17. Test outbox atomicity: successful checkout stores one correctly versioned event with the internal customer UUID; rollback stores none. Use PostgreSQL Testcontainers for database behavior.
18. Run `mvnw.cmd test` and `mvnw.cmd package`; validate with `docker compose config`; smoke-test register → login → cart update → checkout → retry → retrieve session.
19. Confirm Compose starts only Checkout and PostgreSQL, data survives restart, and no Kafka/gRPC or service connections were added.

## Acceptance criteria

- Build succeeds on the agreed Java/Spring Boot baseline.
- Flyway creates the PostgreSQL schema. Missing or weak required secrets fail startup.
- Passwords are BCrypt hashes. Duplicate normalized emails are rejected.
- JWT-protected routes reject missing, invalid, and expired tokens.
- Customers cannot access each other's carts or checkout sessions.
- One user cannot acquire two active carts, including under concurrent requests.
- Repeating checkout submission returns the same session; it does not create a second session.
- Checkout state and `CheckoutSessionSubmitted` outbox row commit or roll back together.
- No order, payment, stock reservation, or event delivery is claimed.
- Compose starts only Checkout and PostgreSQL. The database server is ready for future separate service databases without sharing Checkout data.

## Decisions confirmed

- Use `CheckoutSessionSubmitted`. It means a local Checkout session was saved, not that an Order exists.
- Include the internal customer UUID in the event. Do not include email or other profile details.
- Keep shipping addresses and additional customer profile data out of v1.
- Use Java 21 for Maven compilation and the container runtime.

## Deferred

- Kafka or another event transport and its publisher, retries, delivery guarantees, and operational monitoring.
- gRPC contracts and clients/servers.
- Event consumers and their duplicate-delivery handling.
- Integrations with Catalog, Order, Inventory, Payment, and Notification.
- Pricing, inventory reservation, shipping, order lifecycle, payment, refresh tokens, roles, and cloud deployment.
