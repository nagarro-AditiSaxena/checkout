ALTER TABLE outbox_events
    ADD COLUMN attempts INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ADD COLUMN last_attempt_at TIMESTAMPTZ,
    ADD COLUMN last_error VARCHAR(1000),
    ADD CONSTRAINT outbox_events_attempts_non_negative CHECK (attempts >= 0);

ALTER TABLE outbox_events
    DROP CONSTRAINT outbox_events_status_check,
    DROP CONSTRAINT outbox_events_published_time_check;

ALTER TABLE outbox_events
    ADD CONSTRAINT outbox_events_status_check CHECK (status IN ('PENDING', 'PUBLISHED', 'FAILED')),
    ADD CONSTRAINT outbox_events_published_time_check CHECK (
        (status = 'PUBLISHED' AND published_at IS NOT NULL)
        OR (status <> 'PUBLISHED' AND published_at IS NULL)
    );

CREATE INDEX outbox_events_pending_due_idx
    ON outbox_events (next_attempt_at, created_at)
    WHERE status = 'PENDING';
