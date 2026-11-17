package fr.flowershop.orderservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/** Snapshot immuable, conservé même si le produit disparaît du catalogue. */
@Entity
@Table(name = "order_items")
public class OrderItem {
    @Id
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, updatable = false)
    private Order order;
    @Column(nullable = false, updatable = false)
    private int position;
    @Column(name = "product_id", nullable = false, updatable = false)
    private UUID productId;
    @Column(name = "variant_id", nullable = false, updatable = false)
    private UUID variantId;
    @Column(nullable = false, length = 100, updatable = false)
    private String sku;
    @Column(nullable = false, length = 250, updatable = false)
    private String label;
    @Column(nullable = false, updatable = false)
    private int quantity;
    @Column(name = "unit_price_cents", nullable = false, updatable = false)
    private long unitPriceCents;
    @Column(name = "vat_rate", nullable = false, precision = 5, scale = 2, updatable = false)
    private BigDecimal vatRate;
    @Column(name = "discount_cents", nullable = false, updatable = false)
    private long discountCents;
    @Column(name = "total_cents", nullable = false, updatable = false)
    private long totalCents;

    protected OrderItem() {
    }

    OrderItem(Order order, int position, OrderLineSnapshot line) {
        this.id = UUID.randomUUID();
        this.order = order;
        this.position = position;
        this.productId = line.productId();
        this.variantId = line.variantId();
        this.sku = line.sku();
        this.label = line.label();
        this.quantity = line.quantity();
        this.unitPriceCents = line.unitPriceCents();
        this.vatRate = line.vatRate();
        this.discountCents = line.discountCents();
        this.totalCents = line.totalCents();
    }

    public UUID getId() { return id; }
    public UUID getProductId() { return productId; }
    public UUID getVariantId() { return variantId; }
    public String getSku() { return sku; }
    public String getLabel() { return label; }
    public int getQuantity() { return quantity; }
    public long getUnitPriceCents() { return unitPriceCents; }
    public BigDecimal getVatRate() { return vatRate; }
    public long getDiscountCents() { return discountCents; }
    public long getTotalCents() { return totalCents; }
}
