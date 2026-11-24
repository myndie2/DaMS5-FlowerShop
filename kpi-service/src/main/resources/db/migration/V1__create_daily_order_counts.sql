CREATE TABLE daily_order_counts (
                                    business_date DATE NOT NULL,
                                    order_status VARCHAR(32) NOT NULL,
                                    order_count BIGINT NOT NULL CHECK (order_count >= 0),
                                    refreshed_at TIMESTAMPTZ NOT NULL,
                                    PRIMARY KEY (business_date, order_status)
);