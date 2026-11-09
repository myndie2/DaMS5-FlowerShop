package fr.flowershop.productservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "attribute_translations")
public class AttributeTranslation {

    // Regroupe les colonnes attribute_id et language_id.
    @EmbeddedId
    private AttributeTranslationId id;

    // Nom de la caractéristique dans la langue identifiée par la clé.
    @Column(nullable = false, length = 100)
    private String name;

    // Constructeur utilisé par JPA.
    protected AttributeTranslation() {
    }

    public AttributeTranslation(AttributeTranslationId id, String name) {
        this.id = id;
        this.name = name;
    }

    public AttributeTranslationId getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
