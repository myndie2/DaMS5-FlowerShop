package fr.flowershop.productservice.dto;

import java.util.UUID;

public record VariantResponse(
        UUID variantId,
        UUID productId,
        String sku,
        boolean active
) {
}
