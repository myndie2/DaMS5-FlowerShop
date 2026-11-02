ALTER TABLE categories
    ADD COLUMN deleted_at TIMESTAMP WITH TIME ZONE;

-- Une catégorie supprimée doit être inactive.
ALTER TABLE categories
    ADD CONSTRAINT ck_categories_deleted_inactive
        CHECK (deleted_at IS NULL OR active = FALSE);