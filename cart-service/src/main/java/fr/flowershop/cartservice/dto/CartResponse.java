package fr.flowershop.cartservice.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record CartResponse(
        UUID cartId,
        long version,
        List<CartItemResponse> items,
        BigDecimal subtotal,
        String promotionCode,
        BigDecimal discount,
        BigDecimal total,
        String currency
) {
}
