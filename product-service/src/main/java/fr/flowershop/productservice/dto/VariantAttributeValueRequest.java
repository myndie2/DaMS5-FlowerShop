package fr.flowershop.productservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record VariantAttributeValueRequest(
        @NotNull(message = "Attribute ID is required")
        UUID attributeId,

        @NotBlank(message = "Attribute value is required")
        @Size(max = 255, message = "Attribute value must not exceed 255 characters")
        String value
) {
}
