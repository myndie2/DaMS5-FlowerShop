package fr.flowershop.kpiservice.dto;

import fr.flowershop.kpiservice.models.VariantStockState;
import java.util.UUID;

public record VariantStockObservation(
        UUID productId,
        UUID variantId,
        String sku,
        Integer quantity,
        VariantStockState state
) {
}