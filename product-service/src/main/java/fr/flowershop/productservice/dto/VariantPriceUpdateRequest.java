package fr.flowershop.productservice.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import tools.jackson.databind.annotation.JsonDeserialize;

import java.math.BigDecimal;

public record VariantPriceUpdateRequest(

        @NotNull
        @DecimalMin("0.00")
        @Digits(integer = 10, fraction = 2)
        @JsonDeserialize(using = StrictBigDecimalDeserializer.class)
        BigDecimal amountHt,

        @NotNull
        @PositiveOrZero
        @JsonDeserialize(using = StrictLongDeserializer.class)
        Long expectedVersion
) {
}
