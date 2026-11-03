package fr.flowershop.promotionservice.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;

public record DiscountRequest(
        @NotNull @DecimalMin("0.00") BigDecimal subtotal,
        Set<UUID> productIds
) {
}
