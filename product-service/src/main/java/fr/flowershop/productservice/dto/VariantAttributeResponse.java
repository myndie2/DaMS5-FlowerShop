package fr.flowershop.productservice.dto;

import java.util.UUID;

public record VariantAttributeResponse(
        UUID attributeId,
        String code,
        String name,
        String value
) {
}
