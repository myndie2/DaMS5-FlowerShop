ALTER TABLE carts
    ADD COLUMN anonymous_expires_at TIMESTAMP WITH TIME ZONE;

CREATE INDEX idx_carts_anonymous_expires_at
    ON carts (anonymous_expires_at)
    WHERE anonymous_expires_at IS NOT NULL;
