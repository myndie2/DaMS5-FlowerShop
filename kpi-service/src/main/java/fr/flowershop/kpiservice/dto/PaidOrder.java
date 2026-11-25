package fr.flowershop.kpiservice.dto;

import java.time.Instant;
import java.util.UUID;

public record PaidOrder(
        UUID id,
        Instant createdAt,
        String currency,
        long itemsTotalCents
) {
}