package fr.flowershop.productservice.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

import java.math.BigDecimal;

public record VatRequest(

        @NotBlank
        @Size(max = 100)
        String label,

        @NotNull
        @DecimalMin("0.00")
        @DecimalMax("100.00")
        @Digits(integer = 3, fraction = 2)
        @JsonDeserialize(using = StrictBigDecimalDeserializer.class)
        BigDecimal rate,

        @NotBlank
        @Pattern(regexp = "^[A-Z]{2}$")
        String country
) {
}
