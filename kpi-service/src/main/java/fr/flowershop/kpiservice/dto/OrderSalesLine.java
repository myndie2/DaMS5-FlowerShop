package fr.flowershop.kpiservice.dto;

import java.util.UUID;

public record OrderSalesLine(
        UUID productId,
        UUID variantId,
        String sku,
        String label,
        int quantity
) {
}