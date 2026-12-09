# Kafka Producer Reliability (Checkout)

## Problem

Harden the Checkout to Kafka `OrderRequested` producer path: bounded, predictable timeouts; retries that cannot outlive the application's own timeout; fewer duplicates; visible failures. Producer side only. No REST/gRPC retry. No consumer retry.

## Findings

- Publish path: `CheckoutService.submit` writes an outbox row. `OutboxPollingJob` polls every 1 s. `OutboxEventPublisher.publishNext` calls `KafkaTemplate.send(...).get(sendTimeoutMs)` inside `@Transactional` with `FOR UPDATE SKIP LOCKED`.
- Configuration in `application.properties`: `acks=all`, `enable.idempotence=true`, `JacksonJsonSerializer`, send timeout 5000 ms. `retries`, `delivery.timeout.ms`, `request.timeout.ms`, `max.block.ms`, and backoff use Kafka defaults.
- Failure handling: an exception rolls back, the row stays `PENDING`, and it is retried about every second without limit. There is no attempt count, backoff, maximum attempts, `FAILED` state, or error record.
- Risks:
  - The 5 s application timeout is shorter than the producer's 120 s `delivery.timeout.ms`. A send can succeed after the application treats it as failed, then be published again.
  - `send()` can block up to `max.block.ms` (60 s) outside the `get()` timeout while holding a DB connection and row lock.
  - One failing row at the head of the queue blocks the batch.
  - A crash between the Kafka acknowledgement and the DB commit causes a duplicate (at-least-once, documented).

## Recommendations

### Step 1: producer timeouts (config only)

```properties
spring.kafka.producer.properties[request.timeout.ms]=5000
spring.kafka.producer.properties[delivery.timeout.ms]=10000
spring.kafka.producer.properties[max.block.ms]=3000
spring.kafka.producer.properties[retry.backoff.ms]=200
spring.kafka.producer.properties[retry.backoff.max.ms]=2000
checkout.outbox.send-timeout-ms=${OUTBOX_SEND_TIMEOUT_MS:12000}
```

Keep `acks=all` and idempotence. Kafka requires `delivery.timeout.ms >= request.timeout.ms + linger.ms`. Keep the application send timeout above `delivery.timeout.ms`.

### Step 2: outbox backoff (Flyway V2)


#### Migration `V2__outbox_retry.sql`

- Add `attempts INTEGER NOT NULL DEFAULT 0` (check `>= 0`).
- Add `next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`; existing rows become due immediately.
- Add `last_attempt_at TIMESTAMPTZ` and `last_error VARCHAR(1000)`.
- Recreate `outbox_events_status_check` to allow `PENDING`, `PUBLISHED`, and `FAILED`.
- Recreate `outbox_events_published_time_check` so `published_at` is required only when `PUBLISHED`.
- Add a partial index on `(next_attempt_at, created_at) WHERE status = 'PENDING'`. Keep the V1 index. `V1` is not edited.

#### Entity (`OutboxEventEntity`)

- Add the new fields plus `recordFailure(now, error, nextAttemptAt)` and `markFailed(now, error)`.

#### Repository query

```sql
SELECT * FROM outbox_events
WHERE status = 'PENDING' AND event_type = :eventType AND next_attempt_at <= :now
ORDER BY next_attempt_at, created_at, event_id
LIMIT 1
FOR UPDATE SKIP LOCKED
```

#### Publisher (`publishNext`)

- Return a result: `NONE`, `PUBLISHED`, `RETRY_SCHEDULED`, or `FAILED`.
- Catch send failures inside the transaction. Record the attempt, error, and `next_attempt_at` (or `FAILED`), save, and commit without rethrowing. This persists the failure and releases the row lock.
- `InterruptedException`: restore the interrupt flag and rethrow without recording an attempt.
- Backoff: `min(initial * 2^(attempts-1), max)` with +/-20% jitter. Inject a `Clock` for tests.
- Non-retriable errors (not `org.apache.kafka.common.errors.RetriableException`, such as record too large or serialization errors): `FAILED` immediately.
- Retriable errors: stay `PENDING` with backoff until the maximum attempts, then `FAILED`.

#### Polling job (`OutboxPollingJob`)

- Continue the batch after `RETRY_SCHEDULED` or `FAILED`; the row is no longer due.
- Stop the batch after 3 consecutive retriable failures, since the broker is likely down.
- Log WARN on retry (event ID, attempts, next attempt time) and ERROR on `FAILED`.

#### Configuration

- `checkout.outbox.retry.initial-backoff-ms`, `max-backoff-ms`, `max-attempts`, `max-consecutive-failures`.

#### Ordering

- Backoff lets a later event overtake an earlier failing one. This is acceptable: there is one `OrderRequested` per `checkoutSessionId` (the Kafka key), so there is no per-key ordering to preserve.

#### Manual replay of `FAILED` rows

```sql
UPDATE outbox_events
SET status = 'PENDING', attempts = 0, next_attempt_at = now(), last_error = NULL
WHERE status = 'FAILED';  -- add AND event_id = '<id>' to replay one event
```

### Step 3: tests and docs

- Update `OutboxEventPublisherTests`: a failure now records an attempt instead of throwing.
- Add tests for backoff, non-retriable `FAILED`, maximum attempts, and skipping rows that are not yet due.
- Add a migration test for V2.
- Update `HELP.md` with the new settings and the replay SQL.

## Decisions confirmed

- Implement Step 1 (producer timeouts) and Step 2 (outbox backoff) together.
- Retriable errors: exponential backoff (initial 1 s, max 300 s, +/-20% jitter), `FAILED` after 15 attempts.
- Non-retriable errors (not `RetriableException`): `FAILED` immediately.
- Stop a poll batch after 3 consecutive retriable failures.

## Notes

- Delivery stays at-least-once. The Order consumer must deduplicate by `eventId`.
- The row lock is still held during the Kafka send. Step 1 bounds this to roughly `max.block.ms + delivery.timeout.ms`.
