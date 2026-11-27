CREATE TABLE stock_availability_snapshots (
                                              slot_start TIMESTAMPTZ PRIMARY KEY,
                                              observed_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE variant_stock_observations (
                                            slot_start TIMESTAMPTZ NOT NULL
                                                REFERENCES stock_availability_snapshots (slot_start),
                                            variant_id UUID NOT NULL,
                                            product_id UUID NOT NULL,
                                            sku TEXT NOT NULL,
                                            quantity INTEGER CHECK (quantity >= 0),
                                            state VARCHAR(20) NOT NULL CHECK (
                                                state IN ('AVAILABLE', 'LOW_STOCK', 'UNAVAILABLE', 'NOT_INITIALIZED')
                                                ),
                                            PRIMARY KEY (slot_start, variant_id)
);

CREATE INDEX idx_variant_stock_observations_history
    ON variant_stock_observations (variant_id, slot_start);