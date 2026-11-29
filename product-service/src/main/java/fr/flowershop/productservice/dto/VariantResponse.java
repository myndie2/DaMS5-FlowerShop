package fr.flowershop.productservice.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.UUID;

public record VariantResponse(
        UUID variantId,
        UUID productId,
        String sku,
        boolean active,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long version
) {
}
