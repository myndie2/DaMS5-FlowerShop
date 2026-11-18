package fr.flowershop.orderservice.ports;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Contrat à valider avec ProductService : opération atomique par commande et génération. */
public interface StockReservationPort {
    enum Target { RESERVED, RELEASED, CONFIRMED }
    enum Result { APPLIED, INSUFFICIENT_STOCK, REJECTED }
    record Line(UUID variantId, int quantity) { }
    record Command(UUID orderId, long generation, Target target, List<Line> lines, Instant expiresAt) {
        public String idempotencyKey() { return orderId + ":stock:" + generation; }
    }

    // Même clé = même effet ; une génération ancienne ne peut pas rétablir un stock libéré.
    Result reconcile(Command command);
}
