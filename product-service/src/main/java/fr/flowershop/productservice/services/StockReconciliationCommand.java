package fr.flowershop.productservice.services;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record StockReconciliationCommand(UUID orderId, long generation, Target target,
        Instant expiresAt, List<StockReservationLine> lines) {
    public enum Target { RESERVED, CONFIRMED, RELEASED }
}
