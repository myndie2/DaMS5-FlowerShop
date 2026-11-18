package fr.flowershop.orderservice.models;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Résultat à reprendre par le futur traitement Stripe/remboursement, jamais une action financière automatique. */
@Entity
@Table(name = "order_payment_resolutions")
public class PaymentResolution {
    public enum State { CONFIRMING_STOCK, COMPLETED, COMPENSATION_REQUIRED }
    @Id @Column(name = "payment_id") private UUID paymentId;
    @Column(name = "order_id", nullable = false, updatable = false) private UUID orderId;
    @Column(name = "paid_at", updatable = false) private Instant paidAt;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) private State state;
    @Column(name = "reason_code", length = 60) private String reasonCode;
    @Version private Long version;

    protected PaymentResolution() { }

    public PaymentResolution(UUID paymentId, UUID orderId, Instant paidAt) {
        this.paymentId = paymentId;
        this.orderId = orderId;
        this.paidAt = paidAt;
        this.state = State.CONFIRMING_STOCK;
    }

    public boolean requireCompensation(String code) {
        if (state == State.COMPENSATION_REQUIRED) { return false; }
        state = State.COMPENSATION_REQUIRED;
        reasonCode = code;
        return true;
    }

    public void complete() {
        if (state == State.COMPENSATION_REQUIRED) { throw new IllegalStateException("Compensation à traiter."); }
        state = State.COMPLETED;
    }

    public UUID getPaymentId() { return paymentId; }
    public UUID getOrderId() { return orderId; }
    public Instant getPaidAt() { return paidAt; }
    public State getState() { return state; }
    public String getReasonCode() { return reasonCode; }
    public Long getVersion() { return version; }
}
