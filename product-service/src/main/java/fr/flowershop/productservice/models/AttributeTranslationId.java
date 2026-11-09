package fr.flowershop.productservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

// Représente la clé composée : une caractéristique et une langue.
@Embeddable
public class AttributeTranslationId implements Serializable {

    @Column(name = "attribute_id", nullable = false)
    private UUID attributeId;

    @Column(name = "language_id", nullable = false)
    private UUID languageId;

    // Constructeur utilisé par JPA.
    protected AttributeTranslationId() {
    }

    public AttributeTranslationId(UUID attributeId, UUID languageId) {
        this.attributeId = attributeId;
        this.languageId = languageId;
    }

    public UUID getAttributeId() {
        return attributeId;
    }

    public UUID getLanguageId() {
        return languageId;
    }

    // Deux clés sont égales si leur caractéristique et leur langue sont identiques.
    @Override
    public boolean equals(Object object) {
        if (this == object) {
            return true;
        }

        if (!(object instanceof AttributeTranslationId)) {
            return false;
        }

        AttributeTranslationId other = (AttributeTranslationId) object;

        return Objects.equals(attributeId, other.attributeId) && Objects.equals(languageId, other.languageId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(attributeId, languageId);
    }
}
