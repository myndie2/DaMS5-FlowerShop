package fr.flowershop.kpiservice.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record DailyAverageBasketResult(
        LocalDate businessDate,
        Instant refreshedAt,
        List<DailyAverageBasket> baskets
) {
}