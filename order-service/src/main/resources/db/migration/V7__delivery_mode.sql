ALTER TABLE orders ADD COLUMN delivery_mode VARCHAR(30)
    CHECK (delivery_mode IN ('HOME_DELIVERY', 'STORE_PICKUP'));
ALTER TABLE orders ALTER COLUMN recipient DROP NOT NULL;
ALTER TABLE orders ALTER COLUMN address_line DROP NOT NULL;
ALTER TABLE orders ALTER COLUMN postal_code DROP NOT NULL;
ALTER TABLE orders ALTER COLUMN city DROP NOT NULL;
ALTER TABLE orders ALTER COLUMN country_code DROP NOT NULL;
ALTER TABLE orders ADD CONSTRAINT ck_order_delivery_address CHECK (
    (delivery_mode IS NOT DISTINCT FROM 'STORE_PICKUP' AND recipient IS NULL AND address_line IS NULL
        AND postal_code IS NULL AND city IS NULL AND country_code IS NULL AND shipping_cents = 0)
    OR ((delivery_mode IS NULL OR delivery_mode = 'HOME_DELIVERY') AND recipient IS NOT NULL AND address_line IS NOT NULL
        AND postal_code IS NOT NULL AND city IS NOT NULL AND country_code IS NOT NULL)
);
ALTER TABLE deliveries DROP CONSTRAINT deliveries_status_check;
ALTER TABLE deliveries ADD CONSTRAINT deliveries_status_check
    CHECK (status IN ('TO_PREPARE', 'PREPARING', 'SHIPPED', 'DELIVERED', 'READY_FOR_PICKUP', 'PICKED_UP', 'FAILED', 'RETURNED'));
