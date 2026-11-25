package fr.flowershop.kpiservice.dto;

import java.time.LocalDate;

public record DailyAverageBasket(
        LocalDate businessDate,
        String currency,
        long paidOrderCount,
        long itemsTotalCents,
        long averageBasketCents
) {
}