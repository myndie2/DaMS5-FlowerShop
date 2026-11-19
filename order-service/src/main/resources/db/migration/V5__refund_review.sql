ALTER TABLE refunds ADD COLUMN review_status VARCHAR(30) NOT NULL DEFAULT 'LEGACY'
    CHECK (review_status IN ('REQUESTED', 'APPROVED', 'REJECTED', 'LEGACY'));
ALTER TABLE refunds ADD COLUMN reviewed_by VARCHAR(255);
ALTER TABLE refunds ADD COLUMN reviewed_at TIMESTAMPTZ;
ALTER TABLE refunds ADD CONSTRAINT ck_refunds_review CHECK (
    (review_status IN ('REQUESTED', 'LEGACY') AND reviewed_by IS NULL AND reviewed_at IS NULL)
    OR (review_status IN ('APPROVED', 'REJECTED') AND reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL)
);
ALTER TABLE refunds ADD COLUMN stripe_event_second BIGINT;
