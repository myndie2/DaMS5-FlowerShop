package fr.flowershop.orderservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "refunds")
public class Refund {
    @Id
    private UUID id;
    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;
    @Column(name = "payment_id", nullable = false, updatable = false)
    private UUID paymentId;
    @Column(name = "request_key", nullable = false, length = 100, updatable = false)
    private String requestKey;
    @Column(name = "stripe_refund_id", length = 255)
    private String stripeRefundId;
    @Column(name = "amount_cents", nullable = false, updatable = false)
    private long amountCents;
    @Column(nullable = false, length = 255, updatable = false)
    private String reason;
    @Column(name = "requested_by", nullable = false, length = 255, updatable = false)
    private String requestedBy;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private RefundStatus status = RefundStatus.PENDING;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Version
    private Long version;

    protected Refund() {
    }

    /** Le plafond cumulé/concurrent sera contrôlé par le service transactionnel de remboursement. */
    public Refund(Payment payment, String requestKey, long amountCents,
                  String reason, String requestedBy, Instant createdAt) {
        Objects.requireNonNull(payment);
        if (payment.getStatus() != PaymentStatus.SUCCEEDED) {
            throw new IllegalStateException("Le paiement doit être encaissé.");
        }
        Money.positive(amountCents);
        if (amountCents > payment.getAmountCents()) {
            throw new IllegalArgumentException("Remboursement supérieur au paiement.");
        }
        this.id = UUID.randomUUID();
        this.orderId = payment.getOrderId();
        this.paymentId = payment.getId();
        this.requestKey = ModelChecks.text(requestKey, 100);
        this.amountCents = amountCents;
        this.reason = ModelChecks.text(reason, 255);
        this.requestedBy = ModelChecks.text(requestedBy, 255);
        this.createdAt = Objects.requireNonNull(createdAt);
    }

    public void attachStripeRefund(String refundId) {
        ModelChecks.text(refundId, 255);
        if (!refundId.startsWith("re_") || (stripeRefundId != null && !stripeRefundId.equals(refundId))) {
            throw new IllegalArgumentException("Identifiant de remboursement incompatible.");
        }
        stripeRefundId = refundId;
    }

    public void applyVerifiedStatus(RefundStatus next) {
        Objects.requireNonNull(next);
        if (stripeRefundId == null || (status != RefundStatus.PENDING && status != next)) {
            throw new IllegalStateException("Transition de remboursement interdite.");
        }
        status = next;
    }

    public UUID getId() { return id; }
    public UUID getOrderId() { return orderId; }
    public UUID getPaymentId() { return paymentId; }
    public String getRequestKey() { return requestKey; }
    public String getStripeRefundId() { return stripeRefundId; }
    public long getAmountCents() { return amountCents; }
    public String getReason() { return reason; }
    public String getRequestedBy() { return requestedBy; }
    public RefundStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Long getVersion() { return version; }
}
