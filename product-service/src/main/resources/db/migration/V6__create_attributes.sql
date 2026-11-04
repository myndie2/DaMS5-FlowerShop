CREATE TABLE attributes (
    attribute_id UUID PRIMARY KEY,
    code VARCHAR(50) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    deleted_at TIMESTAMP WITH TIME ZONE,

    CONSTRAINT uk_attributes_code UNIQUE (code),
    CONSTRAINT ck_attributes_code CHECK (code ~ '^[A-Z0-9_]{2,50}$'),
    CONSTRAINT ck_attributes_deleted_inactive CHECK (deleted_at IS NULL OR active = FALSE)
);

CREATE TABLE attribute_translations (
    attribute_id UUID NOT NULL,
    language_id UUID NOT NULL,
    name VARCHAR(100) NOT NULL,

    PRIMARY KEY (attribute_id, language_id),

    CONSTRAINT fk_attribute_translations_attribute
        FOREIGN KEY (attribute_id) REFERENCES attributes (attribute_id),

    CONSTRAINT fk_attribute_translations_language
        FOREIGN KEY (language_id) REFERENCES languages (language_id),

    CONSTRAINT ck_attribute_translations_name
        CHECK (BTRIM(name) <> '')
);
