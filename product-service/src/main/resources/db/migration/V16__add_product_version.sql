ALTER TABLE products
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_products_version CHECK (version >= 0);
