CREATE TABLE vats (
                      vat_id UUID PRIMARY KEY,
                      label VARCHAR(100) NOT NULL,
                      rate NUMERIC(5, 2) NOT NULL,
                      country VARCHAR(2) NOT NULL,

                      CONSTRAINT ck_vats_label CHECK (BTRIM(label) <> ''),
                      CONSTRAINT ck_vats_rate CHECK (rate >= 0 AND rate <= 999.99),
                      CONSTRAINT ck_vats_country CHECK (country ~ '^[A-Z]{2}$')
    );