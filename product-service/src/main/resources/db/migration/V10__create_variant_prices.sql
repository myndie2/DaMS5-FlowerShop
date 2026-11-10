CREATE TABLE variant_prices (
    variant_id UUID PRIMARY KEY,
    amount_ht NUMERIC(12, 2) NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,

    CONSTRAINT fk_variant_prices_variant
        FOREIGN KEY (variant_id) REFERENCES variants (variant_id),

    CONSTRAINT ck_variant_prices_amount_ht
        CHECK (amount_ht >= 0),

    CONSTRAINT ck_variant_prices_version
        CHECK (version >= 0)
);
