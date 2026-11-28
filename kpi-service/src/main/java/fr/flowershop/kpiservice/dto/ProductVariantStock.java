package fr.flowershop.kpiservice.dto;

import java.util.UUID;

public record ProductVariantStock(
        UUID variantId,
        String sku,
        boolean active,
        boolean initialized,
        Integer quantity,
        boolean available
) {
}