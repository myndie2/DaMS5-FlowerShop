package fr.flowershop.productservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
public class ProductTranslationId implements Serializable {

    private static final long serialVersionUID = 1L;

    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(name = "language_id", nullable = false)
    private UUID languageId;

    // Constructeur utilisé par JPA.
    protected ProductTranslationId() {
    }

    public ProductTranslationId(UUID productId, UUID languageId) {
        this.productId = productId;
        this.languageId = languageId;
    }

    public UUID getProductId() {
        return productId;
    }

    public UUID getLanguageId() {
        return languageId;
    }

    // Deux clés sont identiques si elles désignent le même produit et la même langue.
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }

        if (!(other instanceof ProductTranslationId)) {
            return false;
        }

        ProductTranslationId that = (ProductTranslationId) other;

        return Objects.equals(productId, that.productId)
                && Objects.equals(languageId, that.languageId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(productId, languageId);
    }
}