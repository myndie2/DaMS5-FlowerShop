package fr.flowershop.productservice.dto;

import java.util.List;
import java.util.UUID;

public record VariantDetailResponse(
        UUID variantId,
        UUID productId,
        String sku,
        boolean active,
        List<VariantAttributeResponse> attributes
) {
}
