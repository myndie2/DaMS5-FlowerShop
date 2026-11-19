package fr.flowershop.orderservice.services;

import fr.flowershop.orderservice.models.*;
import fr.flowershop.orderservice.ports.RefundGateway;
import fr.flowershop.orderservice.repositories.*;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;

@Service
@ConditionalOnProperty(name = "flowershop.orders.refunds-enabled", havingValue = "true")
public class RefundExecution {
    private final OrderRepository orders;
    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final OutboxEventRepository outbox;
    private final RefundRequests requests;
    private final RefundGateway gateway;
    private final Clock clock;
    private final JdbcTemplate db;
    private final TransactionTemplate tx;

    public RefundExecution(OrderRepository orders, PaymentRepository payments, RefundRepository refunds,
                           OutboxEventRepository outbox, RefundRequests requests, RefundGateway gateway,
                           Clock clock, JdbcTemplate db, PlatformTransactionManager manager) {
        this.orders = orders; this.payments = payments; this.refunds = refunds; this.outbox = outbox;
        this.requests = requests; this.gateway = gateway; this.clock = clock; this.db = db; this.tx = new TransactionTemplate(manager);
    }

    public RefundRequests.View approve(UUID orderId, UUID refundId, String reviewer) {
        requests.decide(orderId, refundId, true, reviewer);
        RefundGateway.Attempt attempt = tx.execute(status -> {
            orders.lockById(orderId).orElseThrow(RefundExecution::notFound);
            Refund refund = refunds.findById(refundId).filter(r -> r.getOrderId().equals(orderId)).orElseThrow(RefundExecution::notFound);
            if (refund.getReviewStatus() != RefundReviewStatus.APPROVED) { throw conflict(); }
            Payment payment = payments.findById(refund.getPaymentId()).orElseThrow(RefundExecution::notFound);
            if (refund.getStripeRefundId() == null && !refund.getReviewedAt().plus(Duration.ofHours(23)).isAfter(clock.instant())) {
                throw conflict();
            }
            return new RefundGateway.Attempt(refund.getId(), payment.getStripeIntentId(), refund.getAmountCents(),
                    payment.getCurrency(), refund.getStripeRefundId());
        });
        RefundGateway.Result remote = gateway.execute(attempt);
        return tx.execute(status -> {
            orders.lockById(orderId).orElseThrow(RefundExecution::notFound);
            Refund refund = refunds.findById(refundId).orElseThrow(RefundExecution::notFound);
            refund.attachStripeRefund(remote.id());
            RefundStatus next = switch (remote.status()) {
                case "pending", "requires_action" -> RefundStatus.PENDING;
                case "succeeded" -> RefundStatus.SUCCEEDED;
                case "failed" -> RefundStatus.FAILED;
                case "canceled" -> RefundStatus.CANCELLED;
                default -> throw CheckoutException.unavailable();
            };
            RefundStatus old = refund.getStatus();
            if (old == RefundStatus.PENDING || old == next) {
                refund.applyVerifiedStatus(next);
                db.update("UPDATE refunds SET stripe_event_second=? WHERE id=?", clock.instant().getEpochSecond(), refund.getId());
                if (old != next) {
                    outbox.save(new OutboxEvent(orderId, "refund." + next.name().toLowerCase(java.util.Locale.ROOT),
                            Map.of("refundId", refundId.toString()), clock.instant()));
                }
            }
            return RefundRequests.View.from(refund);
        });
    }

    private static CheckoutException notFound() { return new CheckoutException(HttpStatus.NOT_FOUND, "REFUND_NOT_FOUND", "Demande introuvable."); }
    private static CheckoutException conflict() { return CheckoutException.conflict("REFUND_CONFLICT", "Demande de remboursement incompatible."); }
}
