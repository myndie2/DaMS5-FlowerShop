package fr.flowershop.cartservice.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record CartItemResponse(
        UUID variantId,
        UUID productId,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal subtotal,
        String currency
) {
}
