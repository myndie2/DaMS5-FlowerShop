package fr.flowershop.kpiservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.util.UUID;

@Embeddable
public class VariantStockObservationValue {

    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(nullable = false, columnDefinition = "text")
    private String sku;

    private Integer quantity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private VariantStockState state;

    public VariantStockState getState() {
        return state;
    }

    protected VariantStockObservationValue() {
    }

    public VariantStockObservationValue(UUID productId, String sku, Integer quantity, VariantStockState state) {
        this.productId = productId;
        this.sku = sku;
        this.quantity = quantity;
        this.state = state;
    }
}