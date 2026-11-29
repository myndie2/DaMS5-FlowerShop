package fr.flowershop.productservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import tools.jackson.databind.annotation.JsonDeserialize;

import java.util.List;

public record VariantAttributesUpdateRequest(
        @NotNull(message = "Attributes list is required")
        List<@NotNull(message = "Attribute entry is required") @Valid VariantAttributeValueRequest> attributes,
        @NotNull(message = "Expected version is required")
        @PositiveOrZero(message = "Expected version must be greater than or equal to zero")
        @JsonDeserialize(using = StrictLongDeserializer.class)
        Long expectedVersion
) {
}
