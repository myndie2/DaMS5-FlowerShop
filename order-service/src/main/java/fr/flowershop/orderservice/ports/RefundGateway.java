package fr.flowershop.orderservice.ports;

import java.util.UUID;

public interface RefundGateway {
    record Attempt(UUID refundId, String paymentIntent, long amount, String currency, String stripeRefundId) { }
    record Result(String id, String status) { }
    Result execute(Attempt attempt);
}
