ALTER TABLE payments ADD COLUMN stripe_event_second BIGINT;
ALTER TABLE stripe_events ADD COLUMN review_reason VARCHAR(32);
CREATE INDEX idx_stripe_event_review ON stripe_events(received_at) WHERE review_reason IS NOT NULL;
