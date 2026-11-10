CREATE TABLE products (
                          product_id UUID PRIMARY KEY,
                          vat_id UUID NOT NULL,
                          active BOOLEAN NOT NULL DEFAULT FALSE,
                          deleted_at TIMESTAMP WITH TIME ZONE,

                          CONSTRAINT fk_products_vat
                              FOREIGN KEY (vat_id) REFERENCES vats (vat_id),

                          CONSTRAINT ck_products_deleted_inactive
                              CHECK (deleted_at IS NULL OR active = FALSE)
);

CREATE TABLE product_translations (
                                      product_id UUID NOT NULL,
                                      language_id UUID NOT NULL,
                                      name VARCHAR(100) NOT NULL,
                                      description TEXT,

                                      PRIMARY KEY (product_id, language_id),

                                      CONSTRAINT fk_product_translations_product
                                          FOREIGN KEY (product_id) REFERENCES products (product_id),

                                      CONSTRAINT fk_product_translations_language
                                          FOREIGN KEY (language_id) REFERENCES languages (language_id),

                                      CONSTRAINT ck_product_translations_name
                                          CHECK (BTRIM(name) <> '')
);

CREATE TABLE product_categories (
                                    product_id UUID NOT NULL,
                                    category_id UUID NOT NULL,

                                    PRIMARY KEY (product_id, category_id),

                                    CONSTRAINT fk_product_categories_product
                                        FOREIGN KEY (product_id) REFERENCES products (product_id),

                                    CONSTRAINT fk_product_categories_category
                                        FOREIGN KEY (category_id) REFERENCES categories (category_id)
);

-- Facilite la recherche des produits associés à une catégorie.
CREATE INDEX idx_product_categories_category_id
    ON product_categories (category_id);

-- Facilite la recherche des produits utilisant une TVA.
CREATE INDEX idx_products_vat_id
    ON products (vat_id);