CREATE TABLE variant_attributes (
    variant_id UUID NOT NULL,
    attribute_id UUID NOT NULL,
    value VARCHAR(255) NOT NULL,

    PRIMARY KEY (variant_id, attribute_id),

    CONSTRAINT fk_variant_attributes_variant
        FOREIGN KEY (variant_id) REFERENCES variants (variant_id),

    CONSTRAINT fk_variant_attributes_attribute
        FOREIGN KEY (attribute_id) REFERENCES attributes (attribute_id),

    CONSTRAINT ck_variant_attributes_value
        CHECK (BTRIM(value) <> '')
);

CREATE INDEX idx_variant_attributes_attribute_id
    ON variant_attributes (attribute_id);
