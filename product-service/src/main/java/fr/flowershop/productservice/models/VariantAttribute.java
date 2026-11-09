package fr.flowershop.productservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "variant_attributes")
public class VariantAttribute {

    @EmbeddedId
    private VariantAttributeId id;

    @Column(nullable = false, length = 255)
    private String value;

    // Constructeur utilisé par JPA.
    protected VariantAttribute() {
    }

    public VariantAttribute(VariantAttributeId id, String value) {
        this.id = id;
        this.value = value;
    }

    public VariantAttribute(UUID variantId, UUID attributeId, String value) {
        this(new VariantAttributeId(variantId, attributeId), value);
    }

    public VariantAttributeId getId() {
        return id;
    }

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }
}
