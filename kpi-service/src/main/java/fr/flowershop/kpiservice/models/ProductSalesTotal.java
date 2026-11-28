package fr.flowershop.kpiservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public class ProductSalesTotal {

    @Column(nullable = false, columnDefinition = "text")
    private String label;

    @Column(nullable = false)
    private long quantity;

    protected ProductSalesTotal() {
    }

    public ProductSalesTotal(String label, long quantity) {
        this.label = label;
        this.quantity = quantity;
    }

    public String getLabel() {
        return label;
    }

    public long getQuantity() {
        return quantity;
    }
}