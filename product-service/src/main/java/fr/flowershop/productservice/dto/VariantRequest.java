package fr.flowershop.productservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record VariantRequest(
        @NotBlank(message = "SKU is required")
        @Size(min = 2, max = 50, message = "SKU length must be between 2 and 50 characters")
        @Pattern(
                regexp = "^[A-Z0-9_-]{2,50}$",
                message = "SKU must contain only uppercase letters, numbers, dashes, or underscores"
        )
        String sku
) {
}
