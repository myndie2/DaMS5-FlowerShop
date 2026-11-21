package fr.flowershop.productservice.services;

import fr.flowershop.productservice.models.StockReservationStatus;
import java.time.Instant;
import java.util.UUID;

public record StockReconciliationResult(UUID orderId, long generation,
        StockReconciliationCommand.Target target, StockReservationStatus status,
        Result result, Instant expiresAt, Code code) {
    public enum Result { APPLIED, INSUFFICIENT_STOCK, REJECTED }
    public enum Code {
        STALE_GENERATION, IDEMPOTENCY_CONFLICT, RESERVATION_EXPIRED,
        RESERVATION_TERMINAL, ALREADY_CONFIRMED, STOCK_UNAVAILABLE
    }
}
