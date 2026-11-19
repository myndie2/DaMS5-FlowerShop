package fr.flowershop.orderservice.services;

import fr.flowershop.orderservice.models.*;
import fr.flowershop.orderservice.ports.PaymentIntentPort;
import fr.flowershop.orderservice.ports.StockReservationPort.Target;
import fr.flowershop.orderservice.repositories.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

@Service
@ConditionalOnProperty(name = "flowershop.orders.payments-enabled", havingValue = "true")
public class PaymentPreparation {
    private final OrderRepository orders;
    private final PaymentRepository payments;
    private final StockWorkflowRepository stocks;
    private final PaymentIntentPort gateway;
    private final Clock clock;
    private final TransactionTemplate tx;

    public PaymentPreparation(OrderRepository orders, PaymentRepository payments, StockWorkflowRepository stocks,
            PaymentIntentPort gateway, Clock clock, PlatformTransactionManager manager) {
        this.orders = orders;
        this.payments = payments;
        this.stocks = stocks;
        this.gateway = gateway;
        this.clock = clock;
        tx = new TransactionTemplate(manager);
    }

    public record Response(UUID paymentId, String clientSecret) {
        @Override public String toString() { return "PaymentResponse[redacted]"; }
    }

    public Response prepare(UUID orderId, String subject, String key) {
        if (!key.matches("[A-Za-z0-9._:-]{1,100}")) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "INVALID_PAYMENT_KEY", "Clé de paiement invalide.");
        }
        var attempt = tx.execute(transaction -> {
            Order order = owned(orderId, subject);
            if (!payable(order)) { throw conflict(); }
            var payment = payments.findByOrderIdAndAttemptKey(orderId, key)
                    .or(() -> payments.findByOrderIdAndStatusNot(orderId, PaymentStatus.CANCELLED))
                    .orElseGet(() -> payments.save(new Payment(order, key, clock.instant())));
            if (!payment.getAttemptKey().equals(key) || payment.getStatus() == PaymentStatus.CANCELLED || payment.getStatus() == PaymentStatus.SUCCEEDED
                    || payment.getStatus() == PaymentStatus.PROCESSING) { throw conflict(); }
            // Stripe peut oublier une clé après 24 h. Ne pas recréer un intent incertain.
            if (payment.getStripeIntentId() == null && !payment.getCreatedAt().plus(Duration.ofHours(23)).isAfter(clock.instant())) {
                throw conflict();
            }
            return new PaymentIntentPort.Attempt(payment.getId(), orderId, payment.getAmountCents(),
                    payment.getCurrency(), payment.getStripeIntentId());
        });
        var intent = gateway.prepare(attempt);
        boolean deliver = Boolean.TRUE.equals(tx.execute(transaction -> {
            Order order = owned(orderId, subject);
            Payment payment = payments.findById(attempt.paymentId()).orElseThrow();
            payment.attachStripeIntent(intent.id());
            if ("canceled".equals(intent.status()) && payment.getStatus() != PaymentStatus.SUCCEEDED) {
                payment.applyVerifiedStatus(PaymentStatus.CANCELLED);
                return false;
            }
            return payable(order) && payment.getStatus() != PaymentStatus.CANCELLED
                    && payment.getStatus() != PaymentStatus.SUCCEEDED && payment.getStatus() != PaymentStatus.PROCESSING
                    && ("requires_action".equals(intent.status()) || "requires_payment_method".equals(intent.status())
                        || "requires_confirmation".equals(intent.status()));
        }));
        if (!deliver || intent.clientSecret() == null || intent.clientSecret().isBlank()) { throw conflict(); }
        return new Response(attempt.paymentId(), intent.clientSecret());
    }

    private Order owned(UUID id, String subject) {
        return orders.lockById(id).filter(order -> order.getCustomerSubject().equals(subject)).orElseThrow(() ->
                new CheckoutException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Commande introuvable."));
    }

    private boolean payable(Order order) {
        return order.getStatus() == OrderStatus.PENDING_PAYMENT && order.getExpiresAt().isAfter(clock.instant())
                && stocks.findById(order.getId()).filter(stock -> stock.getTarget() == Target.RESERVED
                        && stock.getPhase() == StockWorkflow.Phase.DONE).isPresent();
    }

    private static CheckoutException conflict() {
        return CheckoutException.conflict("PAYMENT_NOT_AVAILABLE", "Cette tentative de paiement ne peut pas être préparée.");
    }
}
