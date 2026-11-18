-- Nullable pour conserver les commandes du socle #61 sans inventer leur requête.
ALTER TABLE orders ADD COLUMN request_fingerprint VARCHAR(64)
    CHECK (request_fingerprint ~ '^[0-9a-f]{64}$');
-- Une version du panier ne doit pas être achetée deux fois avec deux clés différentes.
CREATE UNIQUE INDEX uq_orders_cart_checkout
    ON orders (customer_subject, cart_id, cart_version) WHERE request_fingerprint IS NOT NULL;
