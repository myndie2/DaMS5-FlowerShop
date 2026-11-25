CREATE TABLE daily_average_basket_snapshots (
                                                business_date DATE PRIMARY KEY,
                                                refreshed_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE daily_average_baskets (
                                       business_date DATE NOT NULL REFERENCES daily_average_basket_snapshots (business_date),
                                       currency VARCHAR(3) NOT NULL,
                                       paid_order_count BIGINT NOT NULL CHECK (paid_order_count > 0),
                                       items_total_cents BIGINT NOT NULL CHECK (items_total_cents >= 0),
                                       PRIMARY KEY (business_date, currency)
);