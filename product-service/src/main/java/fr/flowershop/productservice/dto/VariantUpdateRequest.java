package fr.flowershop.productservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

import java.util.List;

public record VariantUpdateRequest(
        @NotBlank(message = "SKU is required")
        @Size(min = 2, max = 50, message = "SKU length must be between 2 and 50 characters")
        @Pattern(
                regexp = "^[A-Z0-9_-]{2,50}$",
                message = "SKU must contain only uppercase letters, numbers, dashes, or underscores"
        )
        String sku,
        List<@NotNull(message = "Attribute entry is required") @Valid VariantAttributeValueRequest> attributes,
        @NotNull(message = "Expected version is required")
        @PositiveOrZero(message = "Expected version must be greater than or equal to zero")
        @JsonDeserialize(using = StrictLongDeserializer.class)
        Long expectedVersion
) {
}
