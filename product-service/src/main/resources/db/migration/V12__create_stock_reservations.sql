CREATE TABLE stock_reservations (
    order_id UUID PRIMARY KEY,
    status VARCHAR(20) NOT NULL,
    request_fingerprint CHAR(64) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    confirmed_at TIMESTAMP WITH TIME ZONE,
    released_at TIMESTAMP WITH TIME ZONE,
    expired_at TIMESTAMP WITH TIME ZONE,
    rejected_at TIMESTAMP WITH TIME ZONE,
    failure_code VARCHAR(100),
    version BIGINT NOT NULL DEFAULT 0,

    CONSTRAINT ck_stock_reservations_status
        CHECK (status IN ('RESERVED', 'CONFIRMED', 'RELEASED', 'EXPIRED', 'REJECTED')),

    CONSTRAINT ck_stock_reservations_request_fingerprint
        CHECK (request_fingerprint ~ '^[0-9a-f]{64}$'),

    CONSTRAINT ck_stock_reservations_expiration
        CHECK (expires_at > created_at),

    CONSTRAINT ck_stock_reservations_updated_at
        CHECK (updated_at >= created_at),

    CONSTRAINT ck_stock_reservations_version
        CHECK (version >= 0),

    CONSTRAINT ck_stock_reservations_failure_code
        CHECK (failure_code IS NULL OR length(trim(failure_code)) > 0),

    CONSTRAINT ck_stock_reservations_terminal_timestamps
        CHECK (
            (confirmed_at IS NULL OR confirmed_at BETWEEN created_at AND updated_at)
            AND (released_at IS NULL OR released_at BETWEEN created_at AND updated_at)
            AND (expired_at IS NULL OR expired_at BETWEEN expires_at AND updated_at)
            AND (rejected_at IS NULL OR rejected_at BETWEEN created_at AND updated_at)
        ),

    CONSTRAINT ck_stock_reservations_terminal_state
        CHECK (
            (
                status = 'RESERVED'
                AND confirmed_at IS NULL
                AND released_at IS NULL
                AND expired_at IS NULL
                AND rejected_at IS NULL
                AND failure_code IS NULL
            )
            OR (
                status = 'CONFIRMED'
                AND confirmed_at IS NOT NULL
                AND confirmed_at < expires_at
                AND released_at IS NULL
                AND expired_at IS NULL
                AND rejected_at IS NULL
                AND failure_code IS NULL
            )
            OR (
                status = 'RELEASED'
                AND confirmed_at IS NULL
                AND released_at IS NOT NULL
                AND expired_at IS NULL
                AND rejected_at IS NULL
                AND failure_code IS NULL
            )
            OR (
                status = 'EXPIRED'
                AND confirmed_at IS NULL
                AND released_at IS NULL
                AND expired_at IS NOT NULL
                AND rejected_at IS NULL
                AND failure_code IS NULL
            )
            OR (
                status = 'REJECTED'
                AND confirmed_at IS NULL
                AND released_at IS NULL
                AND expired_at IS NULL
                AND rejected_at IS NOT NULL
                AND failure_code IS NOT NULL
            )
        )
);

CREATE TABLE stock_reservation_items (
    order_id UUID NOT NULL,
    variant_id UUID NOT NULL,
    quantity INTEGER NOT NULL,

    CONSTRAINT pk_stock_reservation_items
        PRIMARY KEY (order_id, variant_id),

    CONSTRAINT fk_stock_reservation_items_reservation
        FOREIGN KEY (order_id) REFERENCES stock_reservations (order_id),

    CONSTRAINT fk_stock_reservation_items_variant
        FOREIGN KEY (variant_id) REFERENCES variants (variant_id),

    CONSTRAINT ck_stock_reservation_items_quantity
        CHECK (quantity > 0)
);

CREATE INDEX idx_stock_reservations_reserved_expires_at
    ON stock_reservations (expires_at, order_id)
    WHERE status = 'RESERVED';

CREATE INDEX idx_stock_reservation_items_variant_id
    ON stock_reservation_items (variant_id);
