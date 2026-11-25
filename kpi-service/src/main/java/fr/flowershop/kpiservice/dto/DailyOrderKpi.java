package fr.flowershop.kpiservice.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;

public record DailyOrderKpi(
        LocalDate businessDate,
        Long totalOrders,
        Map<String, Long> countsByStatus,
        BigDecimal paymentRatePercent,
        BigDecimal expirationRatePercent,
        Instant refreshedAt
) {
}