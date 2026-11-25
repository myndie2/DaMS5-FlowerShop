package fr.flowershop.kpiservice.models;

import java.time.Instant;
import java.time.LocalDate;

public record DailyOrderCount(
        LocalDate businessDate,
        String status,
        long count,
        Instant refreshedAt
) {
}