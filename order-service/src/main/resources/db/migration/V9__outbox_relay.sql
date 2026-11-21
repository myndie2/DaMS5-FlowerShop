-- Attribuer aux événements existants un ordre stable selon leur date enregistrée.
ALTER TABLE outbox_events ADD COLUMN outbox_sequence BIGINT;
CREATE SEQUENCE outbox_event_sequence;
WITH ordered AS (
    SELECT id, row_number() OVER (ORDER BY occurred_at, id) AS sequence
    FROM outbox_events
)
UPDATE outbox_events event SET outbox_sequence = ordered.sequence
FROM ordered WHERE event.id = ordered.id;
SELECT setval('outbox_event_sequence', COALESCE((SELECT max(outbox_sequence) FROM outbox_events), 0) + 1, false);
ALTER TABLE outbox_events ALTER COLUMN outbox_sequence SET DEFAULT nextval('outbox_event_sequence');
ALTER TABLE outbox_events ALTER COLUMN outbox_sequence SET NOT NULL;
ALTER SEQUENCE outbox_event_sequence OWNED BY outbox_events.outbox_sequence;
CREATE UNIQUE INDEX idx_outbox_sequence ON outbox_events(outbox_sequence);
ALTER TABLE outbox_events ADD COLUMN next_attempt_at TIMESTAMPTZ;
ALTER TABLE outbox_events ADD COLUMN lease_token UUID;
ALTER TABLE outbox_events ADD COLUMN lease_until TIMESTAMPTZ;
ALTER TABLE outbox_events ADD COLUMN blocked_at TIMESTAMPTZ;
ALTER TABLE outbox_events ADD COLUMN last_error VARCHAR(40);
ALTER TABLE outbox_events ADD CONSTRAINT ck_outbox_lease CHECK (
    (lease_token IS NULL AND lease_until IS NULL) OR (lease_token IS NOT NULL AND lease_until IS NOT NULL)
);
CREATE INDEX idx_outbox_order_unpublished ON outbox_events(order_id, outbox_sequence) WHERE published_at IS NULL;
CREATE INDEX idx_outbox_due ON outbox_events(next_attempt_at, occurred_at, id)
    WHERE published_at IS NULL AND blocked_at IS NULL;
