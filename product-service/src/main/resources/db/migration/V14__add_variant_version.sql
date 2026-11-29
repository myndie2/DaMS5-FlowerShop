ALTER TABLE variants
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_variants_version CHECK (version >= 0);
