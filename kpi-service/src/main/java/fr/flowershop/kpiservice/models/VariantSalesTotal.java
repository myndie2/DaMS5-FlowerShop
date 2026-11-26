package fr.flowershop.kpiservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.UUID;

@Embeddable
public class VariantSalesTotal {

    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(nullable = false, columnDefinition = "text")
    private String sku;

    @Column(nullable = false, columnDefinition = "text")
    private String label;

    @Column(nullable = false)
    private long quantity;

    protected VariantSalesTotal() {
    }

    public VariantSalesTotal(UUID productId, String sku, String label, long quantity) {
        this.productId = productId;
        this.sku = sku;
        this.label = label;
        this.quantity = quantity;
    }

    public UUID getProductId() {
        return productId;
    }

    public String getSku() {
        return sku;
    }

    public String getLabel() {
        return label;
    }

    public long getQuantity() {
        return quantity;
    }
}