package fr.flowershop.productservice.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import tools.jackson.databind.annotation.JsonDeserialize;

public record VariantStockUpdateRequest(
        @NotNull(message = "Quantity is required")
        @PositiveOrZero(message = "Quantity must be greater than or equal to zero")
        @JsonDeserialize(using = StrictIntegerDeserializer.class)
        Integer quantity,

        @NotNull(message = "Expected version is required")
        @PositiveOrZero(message = "Expected version must be greater than or equal to zero")
        @JsonDeserialize(using = StrictLongDeserializer.class)
        Long expectedVersion
) {
}
