package fr.flowershop.kpiservice.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record StockAvailabilitySummary(
        Instant slotStart,
        Instant observedAt,
        long availableCount,
        long lowStockCount,
        long unavailableCount,
        long notInitializedCount,
        BigDecimal unavailableRatePercent
) {
}