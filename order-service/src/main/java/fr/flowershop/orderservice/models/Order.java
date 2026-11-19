package fr.flowershop.orderservice.models;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "orders")
public class Order {
    @Id
    private UUID id;
    @Column(name = "customer_subject", nullable = false, length = 255, updatable = false)
    private String customerSubject;
    @Column(name = "cart_id", nullable = false, updatable = false)
    private UUID cartId;
    @Column(name = "cart_version", nullable = false, updatable = false)
    private long cartVersion;
    @Column(name = "idempotency_key", nullable = false, length = 100, updatable = false)
    private String idempotencyKey;
    @Column(name = "request_fingerprint", length = 64, updatable = false)
    private String requestFingerprint;
    @Column(nullable = false, length = 3, updatable = false)
    private String currency = Money.CURRENCY;
    @Column(name = "items_total_cents", nullable = false, updatable = false)
    private long itemsTotalCents;
    @Column(name = "shipping_cents", nullable = false, updatable = false)
    private long shippingCents;
    @Column(name = "total_cents", nullable = false, updatable = false)
    private long totalCents;
    @Embedded
    private AddressSnapshot address;
    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_mode", length = 30, updatable = false)
    private DeliveryMode deliveryMode;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private OrderStatus status = OrderStatus.PENDING_PAYMENT;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;
    @Version
    private Long version;
    @OneToMany(mappedBy = "order", cascade = CascadeType.PERSIST)
    @OrderBy("position ASC")
    private List<OrderItem> items = new ArrayList<>();

    protected Order() {
    }

    public Order(String customerSubject, UUID cartId, long cartVersion, String idempotencyKey,
                 AddressSnapshot address, List<OrderLineSnapshot> lines, long shippingCents,
                 Instant createdAt, Instant expiresAt) {
        this(customerSubject, cartId, cartVersion, idempotencyKey, address, lines, shippingCents,
                createdAt, expiresAt, null, true);
    }

    private Order(String customerSubject, UUID cartId, long cartVersion, String idempotencyKey,
                  AddressSnapshot address, List<OrderLineSnapshot> lines, long shippingCents,
                  Instant createdAt, Instant expiresAt, DeliveryMode mode, boolean internal) {
        this.id = UUID.randomUUID();
        this.customerSubject = ModelChecks.text(customerSubject, 255);
        this.cartId = Objects.requireNonNull(cartId);
        if (cartVersion < 0) {
            throw new IllegalArgumentException("Version du panier invalide.");
        }
        this.cartVersion = cartVersion;
        this.idempotencyKey = ModelChecks.text(idempotencyKey, 100);
        this.address = Objects.requireNonNull(address);
        this.deliveryMode = mode;
        this.createdAt = Objects.requireNonNull(createdAt);
        this.expiresAt = Objects.requireNonNull(expiresAt);
        if (!expiresAt.isAfter(createdAt) || lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("Lignes et expiration future requises.");
        }
        // Copie défensive : aucun lien mutable avec le panier ou le catalogue.
        List<OrderLineSnapshot> snapshots = List.copyOf(lines);
        for (int i = 0; i < snapshots.size(); i++) {
            OrderLineSnapshot line = snapshots.get(i);
            this.items.add(new OrderItem(this, i, line));
            this.itemsTotalCents = Math.addExact(this.itemsTotalCents, line.totalCents());
        }
        this.shippingCents = Money.nonNegative(shippingCents);
        this.totalCents = Money.positive(Math.addExact(itemsTotalCents, shippingCents));
    }

    /** Construction de #62 après revalidation serveur, avec empreinte pour les rejeux. */
    public Order(String customerSubject, UUID cartId, long cartVersion, String idempotencyKey,
                 AddressSnapshot address, List<OrderLineSnapshot> lines, long shippingCents,
                 Instant createdAt, Instant expiresAt, String requestFingerprint) {
        this(customerSubject, cartId, cartVersion, idempotencyKey, address, lines, shippingCents, createdAt, expiresAt);
        if (requestFingerprint == null || !requestFingerprint.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Empreinte de requête invalide.");
        }
        this.requestFingerprint = requestFingerprint;
    }

    public Order(String customerSubject, UUID cartId, long cartVersion, String idempotencyKey,
                 AddressSnapshot address, List<OrderLineSnapshot> lines, long shippingCents,
                 Instant createdAt, Instant expiresAt, String requestFingerprint, DeliveryMode deliveryMode) {
        this(customerSubject, cartId, cartVersion, idempotencyKey, address, lines, shippingCents,
                createdAt, expiresAt, deliveryMode, true);
        if (requestFingerprint == null || !requestFingerprint.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Empreinte de requête invalide.");
        }
        this.requestFingerprint = requestFingerprint;
    }

    /** Opération interne après confirmation serveur vérifiée. */
    public void requireStockReservation() {
        requirePending();
        status = OrderStatus.PENDING_STOCK;
    }

    public void stockReserved() {
        if (status != OrderStatus.PENDING_STOCK) {
            throw new IllegalStateException("La commande n’attend pas de réservation.");
        }
        status = OrderStatus.PENDING_PAYMENT;
    }

    /** Opération interne après confirmation serveur vérifiée. */
    public void confirmPayment(Payment payment) {
        if (payment == null || !id.equals(payment.getOrderId())
                || payment.getStatus() != PaymentStatus.SUCCEEDED
                || payment.getAmountCents() != totalCents || !currency.equals(payment.getCurrency())) {
            throw new IllegalArgumentException("Paiement incompatible avec la commande.");
        }
        if (status == OrderStatus.PAID) {
            return;
        }
        requirePending();
        status = OrderStatus.PAID;
    }

    public void cancel() {
        if (status == OrderStatus.CANCELLED) {
            return;
        }
        requireUnpaid();
        status = OrderStatus.CANCELLED;
    }

    public void expire(Instant now) {
        Objects.requireNonNull(now);
        if (status == OrderStatus.EXPIRED) {
            return;
        }
        requireUnpaid();
        if (now.isBefore(expiresAt)) {
            throw new IllegalStateException("La commande n’a pas encore expiré.");
        }
        status = OrderStatus.EXPIRED;
    }

    private void requirePending() {
        if (status != OrderStatus.PENDING_PAYMENT) {
            throw new IllegalStateException("Transition de commande interdite.");
        }
    }

    private void requireUnpaid() {
        if (status != OrderStatus.PENDING_PAYMENT && status != OrderStatus.PENDING_STOCK) {
            throw new IllegalStateException("Transition de commande interdite.");
        }
    }

    public UUID getId() { return id; }
    public String getCustomerSubject() { return customerSubject; }
    public UUID getCartId() { return cartId; }
    public long getCartVersion() { return cartVersion; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getRequestFingerprint() { return requestFingerprint; }
    public String getCurrency() { return currency; }
    public long getItemsTotalCents() { return itemsTotalCents; }
    public long getShippingCents() { return shippingCents; }
    public long getTotalCents() { return totalCents; }
    public AddressSnapshot getAddress() { return address; }
    public DeliveryMode getDeliveryMode() { return deliveryMode; }
    public OrderStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public Long getVersion() { return version; }
    public List<OrderItem> getItems() { return List.copyOf(items); }
}
