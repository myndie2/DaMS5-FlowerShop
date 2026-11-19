-- Renseigne le point de retrait défini pour les commandes de retrait déjà créées.
ALTER TABLE orders DROP CONSTRAINT ck_order_delivery_address;
UPDATE orders SET recipient = 'Polytech Montpellier',
    address_line = 'Bâtiment 31, place Eugène Bataillon', postal_code = '34095',
    city = 'Montpellier Cedex 5', country_code = 'FR'
WHERE delivery_mode = 'STORE_PICKUP' AND recipient IS NULL;
ALTER TABLE orders ALTER COLUMN recipient SET NOT NULL;
ALTER TABLE orders ALTER COLUMN address_line SET NOT NULL;
ALTER TABLE orders ALTER COLUMN postal_code SET NOT NULL;
ALTER TABLE orders ALTER COLUMN city SET NOT NULL;
ALTER TABLE orders ALTER COLUMN country_code SET NOT NULL;
ALTER TABLE orders ADD CONSTRAINT ck_order_pickup_shipping
    CHECK (delivery_mode IS DISTINCT FROM 'STORE_PICKUP' OR shipping_cents = 0);
