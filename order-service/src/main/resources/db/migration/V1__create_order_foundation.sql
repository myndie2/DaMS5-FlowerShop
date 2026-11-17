-- Base dédiée à OrderService ; aucune clé étrangère vers un autre service.
CREATE TABLE orders (
    id UUID PRIMARY KEY,
    customer_subject VARCHAR(255) NOT NULL CHECK (BTRIM(customer_subject) <> ''),
    cart_id UUID NOT NULL,
    cart_version BIGINT NOT NULL CHECK (cart_version >= 0),
    idempotency_key VARCHAR(100) NOT NULL CHECK (BTRIM(idempotency_key) <> ''),
    currency VARCHAR(3) NOT NULL CHECK (currency = 'eur'),
    items_total_cents BIGINT NOT NULL CHECK (items_total_cents >= 0),
    shipping_cents BIGINT NOT NULL CHECK (shipping_cents >= 0),
    total_cents BIGINT NOT NULL CHECK (total_cents > 0),
    recipient VARCHAR(200) NOT NULL CHECK (BTRIM(recipient) <> ''),
    address_line VARCHAR(300) NOT NULL CHECK (BTRIM(address_line) <> ''),
    postal_code VARCHAR(20) NOT NULL CHECK (BTRIM(postal_code) <> ''),
    city VARCHAR(120) NOT NULL CHECK (BTRIM(city) <> ''),
    country_code VARCHAR(2) NOT NULL CHECK (country_code ~ '^[A-Z]{2}$'),
    status VARCHAR(30) NOT NULL CHECK (status IN ('PENDING_PAYMENT', 'PAID', 'CANCELLED', 'EXPIRED')),
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL CHECK (expires_at > created_at),
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    CONSTRAINT uq_orders_request UNIQUE (customer_subject, idempotency_key),
    CONSTRAINT uq_orders_amount UNIQUE (id, total_cents, currency),
    CONSTRAINT ck_orders_total CHECK (total_cents::NUMERIC = items_total_cents::NUMERIC + shipping_cents)
);
CREATE INDEX idx_orders_customer_created ON orders (customer_subject, created_at DESC, id);
CREATE INDEX idx_orders_expiration ON orders (expires_at) WHERE status = 'PENDING_PAYMENT';

CREATE TABLE order_items (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders (id),
    position INTEGER NOT NULL CHECK (position >= 0),
    product_id UUID NOT NULL,
    variant_id UUID NOT NULL,
    sku VARCHAR(100) NOT NULL CHECK (BTRIM(sku) <> ''),
    label VARCHAR(250) NOT NULL CHECK (BTRIM(label) <> ''),
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    unit_price_cents BIGINT NOT NULL CHECK (unit_price_cents >= 0),
    vat_rate NUMERIC(5, 2) NOT NULL CHECK (vat_rate BETWEEN 0 AND 100),
    discount_cents BIGINT NOT NULL CHECK (discount_cents >= 0),
    total_cents BIGINT NOT NULL CHECK (total_cents >= 0),
    CONSTRAINT uq_order_items_position UNIQUE (order_id, position),
    CONSTRAINT ck_order_items_total CHECK (
        total_cents::NUMERIC = unit_price_cents::NUMERIC * quantity - discount_cents)
);

CREATE TABLE payments (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL,
    attempt_key VARCHAR(100) NOT NULL CHECK (BTRIM(attempt_key) <> ''),
    stripe_intent_id VARCHAR(255) UNIQUE CHECK (stripe_intent_id LIKE 'pi\_%' ESCAPE '\'),
    amount_cents BIGINT NOT NULL CHECK (amount_cents > 0),
    currency VARCHAR(3) NOT NULL CHECK (currency = 'eur'),
    status VARCHAR(30) NOT NULL CHECK (status IN
        ('CREATED', 'REQUIRES_ACTION', 'PROCESSING', 'SUCCEEDED', 'FAILED', 'CANCELLED')),
    created_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    CONSTRAINT uq_payments_attempt UNIQUE (order_id, attempt_key),
    CONSTRAINT uq_payments_order_id UNIQUE (id, order_id),
    CONSTRAINT fk_payments_order_amount FOREIGN KEY (order_id, amount_cents, currency)
        REFERENCES orders (id, total_cents, currency),
    CONSTRAINT ck_payments_intent CHECK (status = 'CREATED' OR stripe_intent_id IS NOT NULL)
);
-- Un intent refusé reste réutilisable. Un nouvel intent exige l'annulation du précédent.
CREATE UNIQUE INDEX uq_payments_current ON payments (order_id) WHERE status <> 'CANCELLED';

CREATE TABLE refunds (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders (id),
    payment_id UUID NOT NULL,
    request_key VARCHAR(100) NOT NULL CHECK (BTRIM(request_key) <> ''),
    stripe_refund_id VARCHAR(255) UNIQUE CHECK (stripe_refund_id LIKE 're\_%' ESCAPE '\'),
    amount_cents BIGINT NOT NULL CHECK (amount_cents > 0),
    reason VARCHAR(255) NOT NULL CHECK (BTRIM(reason) <> ''),
    requested_by VARCHAR(255) NOT NULL CHECK (BTRIM(requested_by) <> ''),
    status VARCHAR(30) NOT NULL CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED', 'CANCELLED')),
    created_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    CONSTRAINT uq_refunds_request UNIQUE (payment_id, request_key),
    CONSTRAINT fk_refunds_payment_order FOREIGN KEY (payment_id, order_id) REFERENCES payments (id, order_id),
    CONSTRAINT ck_refunds_external_id CHECK (status = 'PENDING' OR stripe_refund_id IS NOT NULL)
);
CREATE INDEX idx_refunds_order ON refunds (order_id);

CREATE TABLE deliveries (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL UNIQUE REFERENCES orders (id),
    status VARCHAR(30) NOT NULL CHECK (status IN ('PREPARING', 'SHIPPED', 'DELIVERED', 'FAILED', 'RETURNED')),
    carrier VARCHAR(100),
    tracking_number VARCHAR(200),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL CHECK (updated_at >= created_at),
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0)
);

-- Inbox : pas de payload brut contenant potentiellement des données personnelles.
CREATE TABLE stripe_events (
    event_id VARCHAR(255) PRIMARY KEY CHECK (event_id LIKE 'evt\_%' ESCAPE '\'),
    event_type VARCHAR(100) NOT NULL CHECK (BTRIM(event_type) <> ''),
    stripe_object_id VARCHAR(255) NOT NULL CHECK (BTRIM(stripe_object_id) <> ''),
    received_at TIMESTAMPTZ NOT NULL,
    processed_at TIMESTAMPTZ,
    CONSTRAINT ck_stripe_events_dates CHECK (processed_at IS NULL OR processed_at >= received_at)
);

CREATE TABLE outbox_events (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders (id),
    event_type VARCHAR(100) NOT NULL CHECK (BTRIM(event_type) <> ''),
    schema_version INTEGER NOT NULL CHECK (schema_version > 0),
    payload JSONB NOT NULL CHECK (jsonb_typeof(payload) = 'object'),
    occurred_at TIMESTAMPTZ NOT NULL,
    published_at TIMESTAMPTZ,
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    CONSTRAINT ck_outbox_dates CHECK (published_at IS NULL OR published_at >= occurred_at)
);
CREATE INDEX idx_outbox_pending ON outbox_events (occurred_at, id) WHERE published_at IS NULL;
