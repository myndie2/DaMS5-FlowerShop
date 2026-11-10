package fr.flowershop.productservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
public class VariantAttributeId implements Serializable {

    private static final long serialVersionUID = 1L;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "attribute_id", nullable = false)
    private UUID attributeId;

    // Constructeur utilisé par JPA.
    protected VariantAttributeId() {
    }

    public VariantAttributeId(UUID variantId, UUID attributeId) {
        this.variantId = variantId;
        this.attributeId = attributeId;
    }

    public UUID getVariantId() {
        return variantId;
    }

    public UUID getAttributeId() {
        return attributeId;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }

        if (!(other instanceof VariantAttributeId)) {
            return false;
        }

        VariantAttributeId that = (VariantAttributeId) other;

        return Objects.equals(variantId, that.variantId)
                && Objects.equals(attributeId, that.attributeId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(variantId, attributeId);
    }
}
