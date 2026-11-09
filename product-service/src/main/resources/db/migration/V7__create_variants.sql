CREATE TABLE variants (
    variant_id UUID PRIMARY KEY,
    product_id UUID NOT NULL,
    sku VARCHAR(50) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    deleted_at TIMESTAMP WITH TIME ZONE,

    CONSTRAINT fk_variants_product
        FOREIGN KEY (product_id) REFERENCES products (product_id),

    CONSTRAINT uk_variants_sku
        UNIQUE (sku),

    CONSTRAINT ck_variants_sku
        CHECK (sku ~ '^[A-Z0-9_-]{2,50}$'),

    CONSTRAINT ck_variants_deleted_inactive
        CHECK (deleted_at IS NULL OR active = FALSE)
);

CREATE INDEX idx_variants_product_id
    ON variants (product_id);
