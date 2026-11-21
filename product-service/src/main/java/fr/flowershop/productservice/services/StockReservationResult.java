package fr.flowershop.productservice.services;

import fr.flowershop.productservice.models.StockReservationStatus;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record StockReservationResult(
        UUID orderId,
        StockReservationStatus status,
        Instant createdAt,
        Instant expiresAt,
        List<StockReservationLine> lines,
        boolean newlyCreated
) {

    public StockReservationResult {
        Objects.requireNonNull(orderId, "Order ID is required");
        Objects.requireNonNull(status, "Reservation status is required");
        Objects.requireNonNull(createdAt, "Creation time is required");
        Objects.requireNonNull(expiresAt, "Expiration time is required");
        Objects.requireNonNull(lines, "Reservation lines are required");

        if (!expiresAt.isAfter(createdAt)) {
            throw new IllegalArgumentException("Expiration time must be after creation time");
        }
        if (lines.stream().anyMatch(line -> line == null)) {
            throw new IllegalArgumentException(
                    "Reservation lines must not contain null values"
            );
        }

        lines = List.copyOf(lines);
    }
}
