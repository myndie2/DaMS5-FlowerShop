package fr.flowershop.kpiservice.dto;

import fr.flowershop.kpiservice.models.VariantStockState;
import java.time.Instant;

public record VariantStockHistoryPoint(
        Instant slotStart,
        boolean snapshotPresent,
        Instant observedAt,
        VariantStockState state,
        Integer quantity
) {
}