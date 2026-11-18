package fr.flowershop.orderservice.models;

import fr.flowershop.orderservice.ports.StockReservationPort.Target;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "order_stock_workflows")
public class StockWorkflow {
    public enum Phase { PENDING, RUNNING, DONE, REVIEW_REQUIRED }
    @Id @Column(name = "order_id") private UUID orderId;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private Target target;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private Phase phase;
    @Column(nullable = false) private long generation;
    @Column(nullable = false) private int attempts;
    @Column(name = "next_attempt_at", nullable = false) private Instant nextAttemptAt;
    @Column(name = "lease_token") private UUID leaseToken;
    @Column(name = "lease_until") private Instant leaseUntil;
    @Column(name = "last_error_code", length = 60) private String lastErrorCode;
    @Version private Long version;

    protected StockWorkflow() { }

    public StockWorkflow(UUID orderId, Instant now) {
        this.orderId = orderId;
        this.target = Target.RESERVED;
        this.phase = Phase.PENDING;
        this.nextAttemptAt = now;
    }

    public void request(Target next, Instant now) {
        if (target == next) { return; }
        // Libération terminale : une commande abandonnée ne peut pas être ressuscitée.
        if (target == Target.RELEASED) { throw new IllegalStateException("Stock déjà libéré."); }
        target = next;
        generation = Math.incrementExact(generation);
        phase = Phase.PENDING;
        attempts = 0;
        nextAttemptAt = now;
        leaseToken = null;
        leaseUntil = null;
        lastErrorCode = null;
    }

    public boolean due(Instant now) {
        return phase == Phase.PENDING && !nextAttemptAt.isAfter(now)
                || phase == Phase.RUNNING && leaseUntil != null && !leaseUntil.isAfter(now);
    }

    public UUID claim(Instant now, Instant until) {
        if (!due(now)) { throw new IllegalStateException("Opération non disponible."); }
        phase = Phase.RUNNING;
        attempts = Math.incrementExact(attempts);
        leaseToken = UUID.randomUUID();
        leaseUntil = until;
        return leaseToken;
    }

    public boolean owns(UUID token, long expectedGeneration) {
        return phase == Phase.RUNNING && generation == expectedGeneration && token.equals(leaseToken);
    }

    public void done() {
        phase = Phase.DONE;
        leaseToken = null;
        leaseUntil = null;
        lastErrorCode = null;
    }

    public void failed(Instant retryAt, String code, boolean reviewRequired) {
        phase = reviewRequired ? Phase.REVIEW_REQUIRED : Phase.PENDING;
        nextAttemptAt = retryAt;
        lastErrorCode = code;
        leaseToken = null;
        leaseUntil = null;
    }

    public UUID getOrderId() { return orderId; }
    public Target getTarget() { return target; }
    public Phase getPhase() { return phase; }
    public long getGeneration() { return generation; }
    public int getAttempts() { return attempts; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public String getLastErrorCode() { return lastErrorCode; }
    public Long getVersion() { return version; }
}
