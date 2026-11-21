CREATE TABLE stock_reconciliation_commands (
    order_id UUID PRIMARY KEY,
    reconciled BOOLEAN NOT NULL,
    generation BIGINT CHECK (generation >= 0),
    target VARCHAR(20) CHECK (target IN ('RESERVED', 'CONFIRMED', 'RELEASED')),
    fingerprint CHAR(64),
    reservation_fingerprint CHAR(64),
    expires_at TIMESTAMP WITH TIME ZONE,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_stock_reconciliation_command CHECK (
        (generation IS NULL AND target IS NULL AND fingerprint IS NULL)
        OR (reconciled AND generation IS NOT NULL AND target IS NOT NULL
            AND fingerprint IS NOT NULL AND reservation_fingerprint IS NOT NULL
            AND fingerprint ~ '^[0-9a-f]{64}$'
            AND reservation_fingerprint ~ '^[0-9a-f]{64}$' AND expires_at IS NOT NULL)
    )
);
-- Existing reservations belong to the historical protocol.
INSERT INTO stock_reconciliation_commands (order_id, reconciled, updated_at)
SELECT order_id, FALSE, updated_at FROM stock_reservations;
