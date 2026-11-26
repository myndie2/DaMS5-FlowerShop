CREATE TABLE daily_sales_snapshots (
                                       business_date DATE PRIMARY KEY,
                                       refreshed_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE daily_product_sales (
                                     business_date DATE NOT NULL REFERENCES daily_sales_snapshots (business_date),
                                     product_id UUID NOT NULL,
                                     label TEXT NOT NULL,
                                     quantity BIGINT NOT NULL CHECK (quantity > 0),
                                     PRIMARY KEY (business_date, product_id)
);

CREATE TABLE daily_variant_sales (
                                     business_date DATE NOT NULL REFERENCES daily_sales_snapshots (business_date),
                                     variant_id UUID NOT NULL,
                                     product_id UUID NOT NULL,
                                     sku TEXT NOT NULL,
                                     label TEXT NOT NULL,
                                     quantity BIGINT NOT NULL CHECK (quantity > 0),
                                     PRIMARY KEY (business_date, variant_id)
);