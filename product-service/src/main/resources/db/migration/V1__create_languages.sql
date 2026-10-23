CREATE TABLE languages (
                           language_id UUID PRIMARY KEY,
                           code VARCHAR(2) NOT NULL,
                           name VARCHAR(100) NOT NULL,
                           CONSTRAINT uk_languages_code UNIQUE (code), -- Code unique.
                           CONSTRAINT ck_languages_name CHECK (BTRIM(name) <> '') -- Nom non vide et non composé uniquement d'espaces.
);

INSERT INTO languages (language_id, code, name)
VALUES
    ('00000000-0000-4000-8000-000000000001', 'fr', 'Français'),
    ('00000000-0000-4000-8000-000000000002', 'en', 'English'),
    ('00000000-0000-4000-8000-000000000003', 'es', 'Español'),
    ('00000000-0000-4000-8000-000000000004', 'it', 'Italiano');