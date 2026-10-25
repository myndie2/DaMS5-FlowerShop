package fr.flowershop.productservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "category_translations")
public class CategoryTranslation {

    // Regroupe les colonnes category_id et language_id.
    @EmbeddedId
    private CategoryTranslationId id;

    // Nom de la catégorie dans la langue identifiée par la clé.
    @Column(nullable = false, length = 100)
    private String name;

    // Constructeur utilisé par JPA.
    protected CategoryTranslation() {
    }

    public CategoryTranslation(CategoryTranslationId id, String name) {
        this.id = id;
        this.name = name;
    }

    public CategoryTranslationId getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}