package fr.flowershop.promotionservice.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.util.UUID;

public record DiscountItem(
        @NotNull UUID productId,
        @NotNull @DecimalMin("0.00") BigDecimal unitPrice,
        @Positive int quantity
) {
}
