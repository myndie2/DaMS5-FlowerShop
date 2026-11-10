package fr.flowershop.productservice.dto;

import java.time.Instant;
import java.util.UUID;

public record ProductVariantStockResponse(
        UUID variantId,
        String sku,
        boolean active,
        boolean initialized,
        Integer quantity,
        Instant updatedAt,
        Long version,
        boolean available
) {
}
