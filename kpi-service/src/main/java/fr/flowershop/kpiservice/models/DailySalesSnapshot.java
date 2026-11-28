package fr.flowershop.kpiservice.models;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "daily_sales_snapshots")
public class DailySalesSnapshot {

    @Id
    @Column(name = "business_date")
    private LocalDate businessDate;

    @Column(name = "refreshed_at", nullable = false)
    private Instant refreshedAt;

    @ElementCollection
    @CollectionTable(
            name = "daily_product_sales",
            joinColumns = @JoinColumn(name = "business_date"))
    @MapKeyColumn(name = "product_id", nullable = false)
    private Map<UUID, ProductSalesTotal> products = new HashMap<>();

    @ElementCollection
    @CollectionTable(
            name = "daily_variant_sales",
            joinColumns = @JoinColumn(name = "business_date"))
    @MapKeyColumn(name = "variant_id", nullable = false)
    private Map<UUID, VariantSalesTotal> variants = new HashMap<>();

    protected DailySalesSnapshot() {
    }

    public void replaceTotals(
            Map<UUID, ProductSalesTotal> productTotals,
            Map<UUID, VariantSalesTotal> variantTotals) {
        products.clear();
        products.putAll(productTotals);
        variants.clear();
        variants.putAll(variantTotals);
    }

    public Map<UUID, ProductSalesTotal> getProducts() {
        return products;
    }

    public Map<UUID, VariantSalesTotal> getVariants() {
        return variants;
    }

    public Instant getRefreshedAt() {return refreshedAt;}
}