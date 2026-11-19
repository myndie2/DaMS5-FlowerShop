ALTER TABLE deliveries DROP CONSTRAINT deliveries_status_check;
ALTER TABLE deliveries ADD CONSTRAINT deliveries_status_check
    CHECK (status IN ('TO_PREPARE', 'PREPARING', 'SHIPPED', 'DELIVERED', 'FAILED', 'RETURNED'));
CREATE TABLE delivery_history (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    delivery_id UUID NOT NULL REFERENCES deliveries(id),
    old_status VARCHAR(30),
    new_status VARCHAR(30) NOT NULL,
    actor VARCHAR(255) NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    carrier VARCHAR(100),
    tracking_number VARCHAR(200)
);
CREATE INDEX idx_delivery_history_delivery ON delivery_history(delivery_id, occurred_at, id);
