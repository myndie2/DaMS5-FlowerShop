CREATE TABLE categories (
                            category_id UUID PRIMARY KEY,
                            active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE category_translations (
                                       category_id UUID NOT NULL,
                                       language_id UUID NOT NULL,
                                       name VARCHAR(100) NOT NULL,

                                       PRIMARY KEY (category_id, language_id),

                                       CONSTRAINT fk_category_translations_category
                                           FOREIGN KEY (category_id) REFERENCES categories (category_id),

                                       CONSTRAINT fk_category_translations_language
                                           FOREIGN KEY (language_id) REFERENCES languages (language_id),

                                       CONSTRAINT ck_category_translations_name
                                           CHECK (BTRIM(name) <> '')
);