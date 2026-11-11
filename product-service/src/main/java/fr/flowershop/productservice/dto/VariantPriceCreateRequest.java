package fr.flowershop.productservice.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.annotation.JsonDeserialize;

import java.math.BigDecimal;

public record VariantPriceCreateRequest(

        @NotNull
        @DecimalMin("0.00")
        @Digits(integer = 10, fraction = 2)
        @JsonDeserialize(using = StrictBigDecimalDeserializer.class)
        BigDecimal amountHt
) {
}
