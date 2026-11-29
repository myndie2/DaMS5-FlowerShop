-- PostgreSQL validates existing rows before accepting the constraint.
-- A violation aborts this migration and preserves all VAT rates and product references.
ALTER TABLE vats ADD CONSTRAINT ck_vats_checkout_rate CHECK (rate BETWEEN 0 AND 100.00);
