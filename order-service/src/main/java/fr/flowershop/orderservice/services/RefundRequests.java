package fr.flowershop.orderservice.services;

import fr.flowershop.orderservice.models.*;
import fr.flowershop.orderservice.repositories.*;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RefundRequests {
    public record View(UUID id, UUID orderId, UUID paymentId, long amountCents, String reason,
                       RefundReviewStatus reviewStatus, RefundStatus status) {
        static View from(Refund refund) {
            return new View(refund.getId(), refund.getOrderId(), refund.getPaymentId(), refund.getAmountCents(),
                    refund.getReason(), refund.getReviewStatus(), refund.getStatus());
        }
    }

    private final OrderRepository orders;
    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final OutboxEventRepository outbox;
    private final Clock clock;

    public RefundRequests(OrderRepository orders, PaymentRepository payments, RefundRepository refunds,
                          OutboxEventRepository outbox, Clock clock) {
        this.orders = orders;
        this.payments = payments;
        this.refunds = refunds;
        this.outbox = outbox;
        this.clock = clock;
    }

    @Transactional
    public View create(UUID orderId, UUID paymentId, long amount, String reason, String key, String subject) {
        if (key == null || !key.matches("[A-Za-z0-9._:-]{1,100}") || amount <= 0
                || reason == null || reason.isBlank() || reason.length() > 255) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "INVALID_REFUND", "Demande invalide.");
        }
        Order order = orders.lockById(orderId).filter(value -> value.getCustomerSubject().equals(subject))
                .orElseThrow(RefundRequests::notFound);
        Payment payment = payments.findById(paymentId).filter(value -> value.getOrderId().equals(orderId))
                .orElseThrow(RefundRequests::notFound);
        List<Refund> history = refunds.findByOrderIdOrderByCreatedAtAscIdAsc(orderId);
        for (Refund existing : history) {
            if (existing.getPaymentId().equals(paymentId) && existing.getRequestKey().equals(key)) {
                if (existing.getAmountCents() != amount || !existing.getReason().equals(reason)
                        || !existing.getRequestedBy().equals(subject)) {
                    throw conflict();
                }
                return View.from(existing);
            }
        }
        if (payment.getStatus() != PaymentStatus.SUCCEEDED || payment.getStripeIntentId() == null) { throw conflict(); }
        long remaining = payment.getAmountCents();
        for (Refund existing : history) {
            if (existing.getPaymentId().equals(paymentId) && existing.getReviewStatus() != RefundReviewStatus.REJECTED
                    && existing.getStatus() != RefundStatus.FAILED && existing.getStatus() != RefundStatus.CANCELLED) {
                remaining = Math.subtractExact(remaining, existing.getAmountCents());
            }
        }
        if (amount > remaining) { throw conflict(); }
        Refund refund = refunds.save(new Refund(payment, key, amount, reason, subject, clock.instant()));
        outbox.save(new OutboxEvent(order.getId(), "refund.requested",
                Map.of("refundId", refund.getId().toString()), clock.instant()));
        return View.from(refund);
    }

    @Transactional(readOnly = true)
    public List<View> list(UUID orderId, String subject, boolean admin) {
        Order order = orders.findById(orderId).orElseThrow(RefundRequests::notFound);
        if (!admin && !order.getCustomerSubject().equals(subject)) { throw notFound(); }
        return refunds.findByOrderIdOrderByCreatedAtAscIdAsc(orderId).stream().map(View::from).toList();
    }

    @Transactional
    public View decide(UUID orderId, UUID refundId, boolean approve, String reviewer) {
        orders.lockById(orderId).orElseThrow(RefundRequests::notFound);
        Refund refund = refunds.findById(refundId).filter(value -> value.getOrderId().equals(orderId))
                .orElseThrow(RefundRequests::notFound);
        RefundReviewStatus decision = approve ? RefundReviewStatus.APPROVED : RefundReviewStatus.REJECTED;
        if (refund.getReviewStatus() == decision) { return View.from(refund); }
        if (refund.getReviewStatus() != RefundReviewStatus.REQUESTED) { throw conflict(); }
        if (approve) {
            Payment payment = payments.findById(refund.getPaymentId()).orElseThrow(RefundRequests::notFound);
            long remaining = payment.getAmountCents();
            for (Refund item : refunds.findByOrderIdOrderByCreatedAtAscIdAsc(orderId)) {
                if (item.getPaymentId().equals(payment.getId()) && item.getReviewStatus() != RefundReviewStatus.REJECTED
                        && item.getStatus() != RefundStatus.FAILED && item.getStatus() != RefundStatus.CANCELLED) {
                    remaining = Math.subtractExact(remaining, item.getAmountCents());
                }
            }
            if (remaining < 0) { throw conflict(); }
        }
        refund.review(decision, reviewer, clock.instant());
        outbox.save(new OutboxEvent(orderId, approve ? "refund.approved" : "refund.rejected",
                Map.of("refundId", refundId.toString()), clock.instant()));
        return View.from(refund);
    }

    private static CheckoutException notFound() {
        return new CheckoutException(HttpStatus.NOT_FOUND, "REFUND_NOT_FOUND", "Demande introuvable.");
    }

    private static CheckoutException conflict() {
        return CheckoutException.conflict("REFUND_CONFLICT", "Demande de remboursement incompatible.");
    }
}
