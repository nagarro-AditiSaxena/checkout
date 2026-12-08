# Checkout Service
## Summary

Run the Checkout service, PostgreSQL, and a single-node Kafka broker with Docker Compose. Kafka is local-development infrastructure; production should use an externally managed broker.

## Start

1. Start Docker Desktop or another Docker engine.
2. Copy `.env.example` to `.env`.
3. Replace `DB_PASSWORD` and `JWT_SECRET`. Use new local values. The JWT secret must contain at least 32 bytes. Do not commit `.env`.
4. Run `docker compose up --build -d`.
5. View status with `docker compose ps`.

The service listens on port `8081` by default. Change `CHECKOUT_PORT` in `.env` to use another host port.

## Logs and stop

- Follow service logs: `docker compose logs -f checkout`
- Follow Kafka logs: `docker compose logs -f kafka`
- Stop containers and keep database data: `docker compose down`
- Stop containers and delete local database and Kafka data: `docker compose down -v`

The last command deletes both named volumes. It removes all local PostgreSQL data and Kafka messages.

## Event delivery

Checkout publishes version 1 `OrderRequested` events to the `checkout-events` topic, keyed by `checkoutSessionId`. Configure an external broker with `KAFKA_BOOTSTRAP_SERVERS` when running outside Compose. Delivery is at-least-once: the Order consumer must deduplicate by `eventId` and enforce one Order per `checkoutSessionId`.

The publisher retries pending outbox rows after send failures. If Kafka accepts a message but Checkout stops before recording the acknowledgement in PostgreSQL, the event can be sent again. Old demo outbox events with the former event type are left untouched and not published.

## Run tests without containers

Run `./mvnw test` on macOS/Linux or `./mvnw.cmd test` on Windows. PostgreSQL integration tests use Testcontainers. They are skipped when Docker is not available.

