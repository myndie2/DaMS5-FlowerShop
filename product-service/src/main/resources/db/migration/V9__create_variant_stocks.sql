CREATE TABLE variant_stocks (
    variant_id UUID PRIMARY KEY,
    quantity INTEGER NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,

    CONSTRAINT fk_variant_stocks_variant
        FOREIGN KEY (variant_id) REFERENCES variants (variant_id),

    CONSTRAINT ck_variant_stocks_quantity
        CHECK (quantity >= 0),

    CONSTRAINT ck_variant_stocks_version
        CHECK (version >= 0)
);
