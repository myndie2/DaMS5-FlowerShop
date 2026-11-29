ALTER TABLE variant_media_cleanup
    ADD COLUMN recheck_requested BOOLEAN NOT NULL DEFAULT FALSE;
