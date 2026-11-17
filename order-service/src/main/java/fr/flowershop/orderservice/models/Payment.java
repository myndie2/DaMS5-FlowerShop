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
@Table(name = "payments")
public class Payment {
    @Id
    private UUID id;
    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;
    @Column(name = "attempt_key", nullable = false, length = 100, updatable = false)
    private String attemptKey;
    @Column(name = "stripe_intent_id", length = 255)
    private String stripeIntentId;
    @Column(name = "amount_cents", nullable = false, updatable = false)
    private long amountCents;
    @Column(nullable = false, length = 3, updatable = false)
    private String currency = Money.CURRENCY;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private PaymentStatus status = PaymentStatus.CREATED;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Version
    private Long version;

    protected Payment() {
    }

    public Payment(Order order, String attemptKey, Instant createdAt) {
        Objects.requireNonNull(order);
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw new IllegalStateException("Commande non payable.");
        }
        this.id = UUID.randomUUID();
        this.orderId = order.getId();
        this.amountCents = order.getTotalCents();
        this.currency = order.getCurrency();
        this.attemptKey = ModelChecks.text(attemptKey, 100);
        this.createdAt = Objects.requireNonNull(createdAt);
    }

    public void attachStripeIntent(String intentId) {
        ModelChecks.text(intentId, 255);
        if (!intentId.startsWith("pi_") || (stripeIntentId != null && !stripeIntentId.equals(intentId))) {
            throw new IllegalArgumentException("Identifiant Stripe incompatible.");
        }
        stripeIntentId = intentId;
    }

    /** Réservé au futur traitement Stripe vérifié, jamais au retour client. */
    public void applyVerifiedStatus(PaymentStatus next) {
        if (stripeIntentId == null || !status.canTransitionTo(next)) {
            throw new IllegalStateException("Transition de paiement interdite.");
        }
        status = next;
    }

    public UUID getId() { return id; }
    public UUID getOrderId() { return orderId; }
    public String getAttemptKey() { return attemptKey; }
    public String getStripeIntentId() { return stripeIntentId; }
    public long getAmountCents() { return amountCents; }
    public String getCurrency() { return currency; }
    public PaymentStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Long getVersion() { return version; }
}
