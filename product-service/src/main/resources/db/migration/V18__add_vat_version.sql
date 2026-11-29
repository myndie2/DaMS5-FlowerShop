ALTER TABLE vats
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_vats_version CHECK (version >= 0);
