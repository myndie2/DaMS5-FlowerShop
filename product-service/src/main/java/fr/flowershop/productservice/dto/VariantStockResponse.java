package fr.flowershop.productservice.dto;

import java.time.Instant;
import java.util.UUID;

public record VariantStockResponse(
        UUID variantId,
        Integer quantity,
        Instant updatedAt,
        Long version,
        boolean available
) {
}
