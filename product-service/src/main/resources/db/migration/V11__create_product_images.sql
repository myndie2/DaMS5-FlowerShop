CREATE TABLE product_images (
                                image_id UUID PRIMARY KEY,
                                variant_id UUID NOT NULL,
                                storage_key VARCHAR(255) NOT NULL,
                                url VARCHAR(2048) NOT NULL,
                                position INTEGER NOT NULL,
                                content_type VARCHAR(100) NOT NULL,
                                size_bytes BIGINT NOT NULL,
                                created_at TIMESTAMP WITH TIME ZONE NOT NULL,

                                CONSTRAINT fk_product_images_variant
                                    FOREIGN KEY (variant_id) REFERENCES variants (variant_id),

                                CONSTRAINT uk_product_images_storage_key
                                    UNIQUE (storage_key),

                                CONSTRAINT uk_product_images_variant_position
                                    UNIQUE (variant_id, position)
                                        DEFERRABLE INITIALLY DEFERRED,

                                CONSTRAINT ck_product_images_position
                                    CHECK (position >= 0),

                                CONSTRAINT ck_product_images_size
                                    CHECK (size_bytes > 0),

                                CONSTRAINT ck_product_images_storage_key
                                    CHECK (length(trim(storage_key)) > 0),

                                CONSTRAINT ck_product_images_url
                                    CHECK (length(trim(url)) > 0)
);