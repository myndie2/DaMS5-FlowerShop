CREATE TABLE variant_media_cleanup (
    storage_key VARCHAR(255) PRIMARY KEY,
    state VARCHAR(10) NOT NULL DEFAULT 'PENDING'
        CHECK (state IN ('PENDING', 'DONE', 'RETAINED', 'BLOCKED')),
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL,
    lease_token UUID
);

CREATE INDEX idx_variant_media_cleanup_due ON variant_media_cleanup (next_attempt_at)
    WHERE state = 'PENDING';
