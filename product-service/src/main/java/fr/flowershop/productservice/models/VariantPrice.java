package fr.flowershop.productservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "variant_prices")
public class VariantPrice {

    @Id
    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    @Column(name = "amount_ht", nullable = false, precision = 12, scale = 2)
    private BigDecimal amountHt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    // Constructeur utilisé par JPA.
    protected VariantPrice() {
    }

    public VariantPrice(UUID variantId, BigDecimal amountHt, Instant updatedAt) {
        this.variantId = variantId;
        this.amountHt = amountHt;
        this.updatedAt = updatedAt;
    }

    public UUID getVariantId() {
        return variantId;
    }

    public BigDecimal getAmountHt() {
        return amountHt;
    }

    public void setAmountHt(BigDecimal amountHt) {
        this.amountHt = amountHt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public long getVersion() {
        return version;
    }
}
