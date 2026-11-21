package fr.flowershop.productservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
public class StockReservationItemId implements Serializable {

    private static final long serialVersionUID = 1L;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "variant_id", nullable = false)
    private UUID variantId;

    // Constructeur utilisé par JPA.
    protected StockReservationItemId() {
    }

    public StockReservationItemId(UUID orderId, UUID variantId) {
        this.orderId = orderId;
        this.variantId = variantId;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public UUID getVariantId() {
        return variantId;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }

        if (!(other instanceof StockReservationItemId)) {
            return false;
        }

        StockReservationItemId that = (StockReservationItemId) other;

        return Objects.equals(orderId, that.orderId)
                && Objects.equals(variantId, that.variantId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(orderId, variantId);
    }
}
