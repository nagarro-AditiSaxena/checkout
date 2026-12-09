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

### Producer reliability

The producer keeps `acks=all` and `enable.idempotence=true`. Timeouts are bounded and the application send timeout must stay above `delivery.timeout.ms`, otherwise a send could complete after Checkout already treated it as failed.

| Variable | Default | Purpose |
| --- | --- | --- |
| `KAFKA_PRODUCER_REQUEST_TIMEOUT_MS` | 5000 | Per-request broker timeout |
| `KAFKA_PRODUCER_DELIVERY_TIMEOUT_MS` | 10000 | Total producer delivery budget |
| `KAFKA_PRODUCER_MAX_BLOCK_MS` | 3000 | Max block on metadata/buffer in `send()` |
| `KAFKA_PRODUCER_RETRY_BACKOFF_MS` / `_MAX_MS` | 200 / 2000 | Producer-internal retry backoff |
| `OUTBOX_SEND_TIMEOUT_MS` | 12000 | Application wait for the send result |
| `OUTBOX_RETRY_INITIAL_BACKOFF_MS` | 1000 | First outbox retry delay (doubles each attempt, ±20% jitter) |
| `OUTBOX_RETRY_MAX_BACKOFF_MS` | 300000 | Maximum outbox retry delay |
| `OUTBOX_RETRY_MAX_ATTEMPTS` | 15 | Attempts before the row becomes `FAILED` |
| `OUTBOX_RETRY_MAX_CONSECUTIVE_FAILURES` | 3 | Retriable failures after which a polling batch stops |

A retriable failure increments `attempts`, stores `last_error` and sets `next_attempt_at` using exponential backoff; the row stays `PENDING` and other due rows keep flowing. A non-retriable error (serialization or a permanent Kafka error such as `RecordTooLargeException`) marks the row `FAILED` immediately, and reaching the maximum attempts does the same. Unknown errors are treated as retriable.

Inspect and replay failed events manually (fix the cause first):

```sql
SELECT event_id, attempts, last_attempt_at, last_error FROM outbox_events WHERE status = 'FAILED';

UPDATE outbox_events
SET status = 'PENDING', attempts = 0, next_attempt_at = now(), last_error = NULL
WHERE status = 'FAILED';  -- add: AND event_id = '<uuid>' to replay a single event
```

Replays can duplicate an event, so the consumer must deduplicate by `eventId`.

The publisher retries pending outbox rows after send failures. If Kafka accepts a message but Checkout stops before recording the acknowledgement in PostgreSQL, the event can be sent again. Old demo outbox events with the former event type are left untouched and not published.

## Run tests without containers

Run `./mvnw test` on macOS/Linux or `./mvnw.cmd test` on Windows. PostgreSQL integration tests use Testcontainers. They are skipped when Docker is not available.

