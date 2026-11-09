package fr.flowershop.productservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record VariantAttributesUpdateRequest(
        @NotNull(message = "Attributes list is required")
        List<@NotNull(message = "Attribute entry is required") @Valid VariantAttributeValueRequest> attributes
) {
}
