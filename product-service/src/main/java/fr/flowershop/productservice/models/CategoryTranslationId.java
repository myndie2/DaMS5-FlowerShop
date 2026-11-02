package fr.flowershop.productservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

// Représente la clé composée : une catégorie et une langue.
@Embeddable
public class CategoryTranslationId implements Serializable {

    @Column(name = "category_id", nullable = false)
    private UUID categoryId;

    @Column(name = "language_id", nullable = false)
    private UUID languageId;

    // Constructeur utilisé par JPA.
    protected CategoryTranslationId() {
    }

    public CategoryTranslationId(UUID categoryId, UUID languageId) {
        this.categoryId = categoryId;
        this.languageId = languageId;
    }

    public UUID getCategoryId() {
        return categoryId;
    }

    public UUID getLanguageId() {
        return languageId;
    }

    // Deux clés sont égales si leur catégorie et leur langue sont identiques.
    @Override
    public boolean equals(Object object) {
        if (this == object) {
            return true;
        }

        if (!(object instanceof CategoryTranslationId)) {
            return false;
        }

        CategoryTranslationId other = (CategoryTranslationId) object;

        return Objects.equals(categoryId, other.categoryId) && Objects.equals(languageId, other.languageId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(categoryId, languageId);
    }
}