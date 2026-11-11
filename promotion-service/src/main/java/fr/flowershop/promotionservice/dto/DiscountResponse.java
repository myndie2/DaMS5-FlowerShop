package fr.flowershop.promotionservice.dto;

import java.math.BigDecimal;

public record DiscountResponse(
        String code,
        boolean eligible,
        BigDecimal subtotal,
        BigDecimal discountAmount,
        BigDecimal total
) {
}
