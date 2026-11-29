package fr.flowershop.productservice.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.UUID;

public record VariantDetailResponse(
        UUID variantId,
        UUID productId,
        String sku,
        boolean active,
        List<VariantAttributeResponse> attributes,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long version
) {
}
