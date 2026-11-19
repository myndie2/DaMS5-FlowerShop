package fr.flowershop.orderservice.ports;

import java.util.UUID;

public interface PaymentIntentPort {
    record Attempt(UUID paymentId, UUID orderId, long amount, String currency, String intentId) { }
    record Intent(String id, String status, String clientSecret) {
        @Override public String toString() { return "Intent[redacted]"; }
    }
    Intent prepare(Attempt attempt);
}
