# Checkout Service Plan

**Status:** For review  
**Service:** Checkout  
**Java:** 21  
**Framework:** Spring Boot 4.2.0  
**Database:** PostgreSQL

## 1. Purpose

Build one Checkout service.

The service must:
- Register users.
- Log in users.
- Protect requests with JSON Web Tokens (JWTs).
- Store each user's cart.
- Save a checkout session when a user submits a cart.
- Save an event for later delivery.
- Run in a container with PostgreSQL.

Do not connect to other services in this version.
Do not add Kafka or gRPC in this version.

## 2. Terms

- **Checkout session:** Data that Checkout saves when a user submits a cart. It is not an order.
- **Event:** A record of something that happened in Checkout.
- **Outbox:** A database table that stores events for later delivery.
- **JWT:** A signed token that identifies a user.
- **SKU:** A product identifier.

## 3. Scope

### Include

- User registration and login.
- A protected user profile route.
- Cart read, add, update, and remove actions.
- Checkout-session creation and read actions.
- PostgreSQL storage and Flyway database changes.
- The `CheckoutSessionSubmitted` event.
- A database outbox for events.
- Tests and local container setup.

### Do not include

- Connections to Catalog, Order, Inventory, Payment, or Notification.
- Kafka or gRPC clients, servers, topics, or event handlers.
- Product or price lookup.
- Stock checks or stock reservation.
- Shipping data or extra customer profile data.
- Order creation, payment, or notification work.
- Refresh tokens, user roles, or account recovery.
- Cloud deployment.

A checkout session does not mean that an order exists.
It does not mean that stock is reserved.
It does not mean that a payment is complete.
Store only the SKU and quantity in each cart item.
Do not trust prices from the user.

## 4. Service boundaries

Use this request flow:

`HTTP request → controller → service → database repository → PostgreSQL`

Use these rules:
- Controllers use request and response data objects.
- Do not return database objects from API routes.
- Get the user ID from the valid JWT.
- Do not accept a user ID from the request body.
- Keep Checkout data private to Checkout.
- Use Flyway to create and change the database schema.
- Make Hibernate check the schema. Do not let Hibernate change it.

Run one PostgreSQL server in Docker Compose.
Create one Checkout database and one Checkout database user.

A PostgreSQL server can host databases for other services later.
Give each service its own database and database user.
Do not let other services read or write Checkout tables.
Do not add other services to this Docker Compose setup.

## 5. API routes

Require a valid JWT for all routes except registration and login.
Send the token in the `Authorization: Bearer <token>` header.

| Method and route | Action |
|---|---|
| `POST /api/auth/register` | Validate the email and password. Create the user. Return a safe user view and a JWT. Return a conflict for a duplicate email. |
| `POST /api/auth/login` | Check the email and password. Return a safe user view and a JWT. Use one error for all invalid login details. |
| `GET /api/auth/me` | Return the signed-in user's safe profile. |
| `GET /api/cart` | Return the user's active cart. Return an empty cart view if no cart exists. Do not create a database row for this read. |
| `PUT /api/cart/items/{sku}` | Add an item or set its quantity. Reject zero and negative quantities. |
| `DELETE /api/cart/items/{sku}` | Remove the item from the user's cart. |
| `POST /api/checkouts` | Request body: `{"cartId":"<cart-uuid>"}`. Submit that non-empty active cart. Return the same session when the user retries with the same `cartId`. |
| `GET /api/checkouts/{id}` | Return the session to its owner. Do not show another user's session. |

Use one error format for invalid input, duplicate email, login failure, invalid token, missing data, and invalid state.

## 6. Database records

Create these records:

- **User:** UUID, normalized email, password hash, and creation time.
- **Cart:** UUID, user UUID, state, and time fields.
- **Cart item:** Cart UUID, SKU, and positive quantity.
- **Checkout session:** UUID, user UUID, source cart UUID, state, and creation time.
- **Checkout item:** Checkout-session UUID, SKU, and quantity.
- **Outbox event:** Event UUID, event name, version, session UUID, event data, creation time, and state.

Add these database rules:
- Each normalized email is unique.
- Each cart has only one row for each SKU.
- Each item quantity is greater than zero.
- Each user has no more than one active cart.
- Each cart can create no more than one checkout session.
- Each checkout session belongs to one user.

Use foreign keys and indexes for user and cart lookups.
Use UTC for stored times.

Lock the user database row while the service checks for or creates an active cart.
Use a PostgreSQL partial unique index as a second check.
If two requests try to create a cart at once, one request creates it.
The other request uses the cart that already exists.

## 7. Cart and checkout rules

Set cart state to `ACTIVE` when the service creates a cart.
Set cart state to `SUBMITTED` when checkout succeeds.
Set the checkout-session state to `SUBMITTED`.

Do not use `PAID`, `FULFILLED`, or `ORDERED` states.
Other services own those actions.
Create a new active cart when the user next changes the cart.

Make checkout submission safe to repeat:
The client gets `cartId` from `GET /api/cart` and sends it in the request body.
1. Lock the signed-in user's row.
2. Lock the cart identified by `cartId`. Check that it belongs to the signed-in user.
3. If the cart already has a checkout session, return that session.
4. Check that the cart is active and has items.
5. Create the checkout session and item records.
6. Mark the cart as submitted.
7. Save the event to the outbox.
8. Commit all changes in one database transaction.

Add a unique rule for the source cart on the checkout session.
Test two checkout requests that start at the same time.
Both requests must return the same checkout session.

## 8. Login and security

- Use BCrypt to hash each password.
- Never store or return a raw password.
- Check email format and length.
- Set and document password length limits.
- Convert email to the agreed format before storage and lookup.
- Use a unique database rule for email. A code check alone cannot stop two matching sign-ups at once.
- Put the user's UUID in the JWT subject.
- Add the token issuer, issue time, and expiry time.
- Check the token signature, issuer, and expiry on each protected request.
- Set the token lifetime in configuration.
- Read the signing key from environment settings.
- Stop the service if the key is missing or too weak.
- Do not commit the signing key.
- Do not log passwords, tokens, or signing keys.
- Use the same login error for an unknown email and a wrong password.
- Use stateless login. Do not add a refresh token or user roles in this version.

## 9. Event and outbox

Use the event name `CheckoutSessionSubmitted`.
Use event version `1`.

The event means that Checkout saved a checkout session.
The event does not mean that an order exists.

Include these event fields:
- Event UUID.
- Event name and version.
- Time of the event in UTC.
- Checkout-session UUID.
- Internal customer UUID.
- SKU and quantity for each item.

Do not include the customer's email.
Do not include passwords, JWTs, signing keys, or prices from the user.

Save the outbox event in the same transaction as the checkout session.
If the transaction fails, do not save the event.
This keeps the checkout data and event data together.

Keep outbox events pending in this version.
Do not send them to Kafka or another service.
Do not add an event sender, event receiver, topic, retry job, or delivery promise.
Add those parts after the team selects an event transport.

## 10. Build steps

### Step 1: Project setup

1. Set the Maven Java version to 21 in `pom.xml`.
2. Use Java 21 in the Docker build and run stages.
3. Add Spring Data JPA, Spring Security, validation, PostgreSQL, Flyway, and Spring-compatible JWT support.
4. Read database and JWT settings from environment variables.
5. Add Flyway database changes for all records in Section 6.

### Step 2: User login

6. Add registration and login routes.
7. Add email and password checks.
8. Add BCrypt password hashing.
9. Add JWT creation and checks.
10. Require a valid JWT for profile, cart, and checkout routes.
11. Add one safe error format for API errors.

### Step 3: Cart and checkout

12. Add cart read, add, set, and remove actions.
13. Check the user ID on every cart and checkout read or write.
14. Lock the user row when the service creates an active cart.
15. Lock the cart row during checkout submission.
16. Save the checkout session, item records, cart state, and outbox event in one transaction.
17. Return the saved session when the user repeats a successful checkout request.

### Step 4: Containers

18. Add a multi-stage Java 21 Dockerfile.
19. Run the application as a non-root user in the final image.
20. Add Docker Compose with only Checkout and PostgreSQL.
21. Add a database health check and a named data volume.
22. Use a separate Checkout database and database user.
23. Add `.env.example`. Add `.env` to `.gitignore`.
24. Document how to start, stop, view logs, and reset the local database.

### Step 5: Tests

25. Test registration, duplicate email, login, and password hashing.
26. Test valid, missing, invalid, and expired JWTs.
27. Test that one user cannot read or change another user's cart or checkout.
28. Test concurrent cart creation. Confirm that one user has only one active cart.
29. Retry checkout with the same `cartId`. Confirm that both requests return the same session.
30. Test checkout rollback. Confirm that the database does not keep a checkout or outbox event.
31. Test successful checkout. Confirm that the checkout and event both exist.
32. Use PostgreSQL Testcontainers for database tests.
33. Run `mvnw.cmd test` and `mvnw.cmd package`.
34. Check the Compose file with `docker compose config`.
35. Start the containers and test registration, login, cart update, checkout, retry, and session read.
36. Restart the containers. Confirm that PostgreSQL keeps the data.
37. Confirm that no Kafka, gRPC, or other service connection exists.

## 11. Acceptance checks

The work is complete when:
- The service builds with Java 21.
- Flyway creates the PostgreSQL tables.
- The service stops if the signing key is missing or weak.
- Passwords are stored as BCrypt hashes.
- Protected routes reject invalid or expired JWTs.
- Each user can only read and change their own data.
- Concurrent requests do not create two active carts.
- Repeated checkout requests with the same `cartId` return the same session.
- Checkout and its outbox event save or fail together.
- The event has version 1 and the agreed fields.
- Docker Compose starts only Checkout and PostgreSQL.
- PostgreSQL data stays after a container restart.
- No other service or event transport is connected.

## 12. Decisions for this version

- Use Java 21 for Maven and Docker.
- Use `CheckoutSessionSubmitted` for the event name.
- Include the internal customer UUID in the event. Do not include email.
- Do not collect shipping addresses or extra customer data.
- Save events in the outbox. Do not send them in this version.
- Use a separate database and database user for each service.
