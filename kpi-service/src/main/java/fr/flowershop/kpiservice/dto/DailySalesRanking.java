package fr.flowershop.kpiservice.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record DailySalesRanking(
        LocalDate businessDate,
        List<ProductSales> products,
        List<VariantSales> variants
) {
    public record ProductSales(UUID productId, String label, long quantity) {
    }

    public record VariantSales(UUID variantId, UUID productId, String sku, String label, long quantity) {
    }
}