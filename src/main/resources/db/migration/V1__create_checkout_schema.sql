CREATE TABLE users (
    id UUID PRIMARY KEY,
    email VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT users_email_normalized CHECK (email = LOWER(BTRIM(email)))
);

CREATE TABLE carts (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT carts_status_check CHECK (status IN ('ACTIVE', 'SUBMITTED')),
    CONSTRAINT carts_id_user_unique UNIQUE (id, user_id)
);

CREATE UNIQUE INDEX carts_one_active_per_user
    ON carts (user_id)
    WHERE status = 'ACTIVE';

CREATE TABLE cart_items (
    id UUID PRIMARY KEY,
    cart_id UUID NOT NULL REFERENCES carts (id) ON DELETE CASCADE,
    sku VARCHAR(100) NOT NULL,
    quantity INTEGER NOT NULL,
    CONSTRAINT cart_items_sku_not_blank CHECK (BTRIM(sku) <> ''),
    CONSTRAINT cart_items_quantity_positive CHECK (quantity > 0),
    CONSTRAINT cart_items_cart_sku_unique UNIQUE (cart_id, sku)
);

CREATE TABLE checkout_sessions (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users (id),
    source_cart_id UUID NOT NULL UNIQUE,
    status VARCHAR(20) NOT NULL DEFAULT 'SUBMITTED',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT checkout_sessions_status_check CHECK (status = 'SUBMITTED'),
    CONSTRAINT checkout_sessions_cart_owner_fk FOREIGN KEY (source_cart_id, user_id)
        REFERENCES carts (id, user_id)
);

CREATE INDEX checkout_sessions_user_created_idx
    ON checkout_sessions (user_id, created_at DESC);

CREATE TABLE checkout_items (
    id UUID PRIMARY KEY,
    checkout_session_id UUID NOT NULL REFERENCES checkout_sessions (id) ON DELETE CASCADE,
    sku VARCHAR(100) NOT NULL,
    quantity INTEGER NOT NULL,
    CONSTRAINT checkout_items_sku_not_blank CHECK (BTRIM(sku) <> ''),
    CONSTRAINT checkout_items_quantity_positive CHECK (quantity > 0)
);

CREATE TABLE outbox_events (
    event_id UUID PRIMARY KEY,
    event_type VARCHAR(100) NOT NULL,
    schema_version INTEGER NOT NULL,
    checkout_session_id UUID NOT NULL REFERENCES checkout_sessions (id),
    payload JSONB NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    published_at TIMESTAMPTZ,
    CONSTRAINT outbox_events_version_positive CHECK (schema_version > 0),
    CONSTRAINT outbox_events_status_check CHECK (status IN ('PENDING', 'PUBLISHED')),
    CONSTRAINT outbox_events_published_time_check CHECK (
        (status = 'PENDING' AND published_at IS NULL)
        OR (status = 'PUBLISHED' AND published_at IS NOT NULL)
    )
);

CREATE INDEX outbox_events_status_created_idx
    ON outbox_events (status, created_at);
