ALTER TABLE orders DROP CONSTRAINT orders_status_check;
ALTER TABLE orders ADD CONSTRAINT orders_status_check
    CHECK (status IN ('PENDING_STOCK', 'PENDING_PAYMENT', 'PAID', 'CANCELLED', 'EXPIRED'));

CREATE TABLE order_stock_workflows (
    order_id UUID PRIMARY KEY REFERENCES orders (id),
    target VARCHAR(20) NOT NULL CHECK (target IN ('RESERVED', 'RELEASED', 'CONFIRMED')),
    phase VARCHAR(20) NOT NULL CHECK (phase IN ('PENDING', 'RUNNING', 'DONE', 'REVIEW_REQUIRED')),
    generation BIGINT NOT NULL DEFAULT 0 CHECK (generation >= 0),
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at TIMESTAMPTZ NOT NULL,
    lease_token UUID,
    lease_until TIMESTAMPTZ,
    last_error_code VARCHAR(60),
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    CONSTRAINT ck_stock_lease CHECK (
        (phase = 'RUNNING' AND lease_token IS NOT NULL AND lease_until IS NOT NULL)
        OR (phase <> 'RUNNING' AND lease_token IS NULL AND lease_until IS NULL))
);
CREATE INDEX idx_stock_workflows_due ON order_stock_workflows (next_attempt_at, order_id)
    WHERE phase IN ('PENDING', 'RUNNING');

CREATE TABLE order_payment_resolutions (
    payment_id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders (id),
    paid_at TIMESTAMPTZ,
    state VARCHAR(30) NOT NULL CHECK (state IN ('CONFIRMING_STOCK', 'COMPLETED', 'COMPENSATION_REQUIRED')),
    reason_code VARCHAR(60),
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    FOREIGN KEY (payment_id, order_id) REFERENCES payments (id, order_id),
    CHECK (state <> 'COMPENSATION_REQUIRED' OR reason_code IS NOT NULL)
);
CREATE INDEX idx_payment_resolutions_order ON order_payment_resolutions (order_id);
