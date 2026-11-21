package fr.flowershop.orderservice.services;

import fr.flowershop.orderservice.config.StockLifecycleProperties;
import fr.flowershop.orderservice.dto.OrderView;
import fr.flowershop.orderservice.models.*;
import fr.flowershop.orderservice.ports.StockReservationPort;
import fr.flowershop.orderservice.ports.StockReservationRejected;
import fr.flowershop.orderservice.ports.StockReservationPort.Target;
import fr.flowershop.orderservice.ports.StockReservationPort.Result;
import fr.flowershop.orderservice.repositories.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class OrderLifecycleService {
    private final OrderRepository orders;
    private final PaymentRepository payments;
    private final StockWorkflowRepository workflows;
    private final PaymentResolutionRepository resolutions;
    private final OutboxEventRepository outbox;
    private final StockReservationPort stock;
    private final StockLifecycleProperties settings;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final DeliveryService delivery;

    public OrderLifecycleService(OrderRepository orders, PaymentRepository payments, StockWorkflowRepository workflows,
            PaymentResolutionRepository resolutions, OutboxEventRepository outbox, StockReservationPort stock,
            StockLifecycleProperties settings, Clock clock, PlatformTransactionManager manager, DeliveryService delivery) {
        this.delivery = delivery;
        this.orders = orders;
        this.payments = payments;
        this.workflows = workflows;
        this.resolutions = resolutions;
        this.outbox = outbox;
        this.stock = stock;
        this.settings = settings;
        this.clock = clock;
        this.transaction = new TransactionTemplate(manager);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void onCreated(Order order, Instant now) {
        if (!settings.enabled()) { return; }
        order.requireStockReservation();
        workflows.save(new StockWorkflow(order.getId(), now));
    }

    public OrderView cancel(UUID orderId, String subject, long expectedVersion) {
        return transaction.execute(tx -> {
            Order order = locked(orderId);
            if (!order.getCustomerSubject().equals(subject)) { throw notFound(); }
            if (order.getStatus() == OrderStatus.CANCELLED) { return OrderView.from(order); }
            if (!unpaid(order) || !payments.findByOrderIdAndStatus(orderId, PaymentStatus.SUCCEEDED).isEmpty()) {
                throw CheckoutException.conflict("ORDER_NOT_CANCELLABLE", "Cette commande ne peut plus être annulée.");
            }
            if (order.getVersion() != expectedVersion) {
                throw CheckoutException.conflict("ORDER_CHANGED", "La commande a changé ; recharge-la.");
            }
            order.cancel();
            requestRelease(order, now());
            event(order, "order.cancelled", "CUSTOMER_REQUEST");
            orders.flush();
            return OrderView.from(order);
        });
    }

    public int expireDueOrders() {
        if (!settings.enabled()) { return 0; }
        List<UUID> ids = orders.findExpiredIds(List.of(OrderStatus.PENDING_STOCK, OrderStatus.PENDING_PAYMENT),
                now(), PaymentResolution.State.CONFIRMING_STOCK, PageRequest.of(0, settings.batchSize()));
        int changed = 0;
        for (UUID id : ids) {
            if (expireOne(id)) { changed++; }
        }
        return changed;
    }

    public boolean expireOne(UUID id) {
        return Boolean.TRUE.equals(transaction.execute(tx -> {
            Order order = locked(id);
            if (!unpaid(order) || order.getExpiresAt().isAfter(now()) || confirming(order.getId())) { return false; }
            order.expire(now());
            requestRelease(order, now());
            // Un succès déjà reçu mais sans preuve temporelle reste visible et exige une compensation.
            for (Payment payment : payments.findByOrderIdAndStatus(id, PaymentStatus.SUCCEEDED)) {
                PaymentResolution outcome = resolutions.findById(payment.getId())
                        .orElseGet(() -> new PaymentResolution(payment.getId(), id, null));
                compensate(order, outcome, "EXPIRED_PAYMENT");
            }
            event(order, "order.expired", "PAYMENT_TIMEOUT");
            return true;
        }));
    }

    /** Entrée interne pour le futur webhook : Payment doit déjà être vérifié et SUCCEEDED en base. */
    public void recordVerifiedPayment(UUID paymentId, Instant verifiedPaidAt) {
        Payment reference = payments.findById(paymentId).orElseThrow(() ->
                CheckoutException.conflict("PAYMENT_UNKNOWN", "Paiement inconnu."));
        transaction.executeWithoutResult(tx -> {
            Order order = locked(reference.getOrderId());
            Payment payment = payments.findById(paymentId).orElseThrow();
            if (payment.getStatus() != PaymentStatus.SUCCEEDED || payment.getStripeIntentId() == null
                    || payment.getAmountCents() != order.getTotalCents()
                    || !order.getCurrency().equals(payment.getCurrency()) || verifiedPaidAt == null
                    || verifiedPaidAt.isBefore(payment.getCreatedAt()) || verifiedPaidAt.isAfter(now().plusSeconds(300))) {
                throw CheckoutException.conflict("PAYMENT_NOT_VERIFIED", "Confirmation de paiement incompatible.");
            }
            if (resolutions.existsById(paymentId)) { return; }
            PaymentResolution outcome = new PaymentResolution(paymentId, order.getId(),
                    verifiedPaidAt.truncatedTo(ChronoUnit.MICROS));
            if (order.getStatus() == OrderStatus.PAID) {
                outcome.complete();
                resolutions.save(outcome);
                return;
            }
            StockWorkflow workflow = workflows.findById(order.getId()).orElse(null);
            if (order.getStatus() != OrderStatus.PENDING_PAYMENT || !verifiedPaidAt.isBefore(order.getExpiresAt())
                    || workflow == null || workflow.getTarget() == Target.RELEASED) {
                if (unpaid(order)) {
                    if (order.getExpiresAt().isAfter(now())) {
                        order.cancel();
                        event(order, "order.cancelled", "UNRESERVED_PAYMENT");
                    } else {
                        order.expire(now());
                        event(order, "order.expired", "LATE_PAYMENT");
                    }
                }
                requestRelease(order, now());
                compensate(order, outcome, "LATE_OR_UNRESERVED_PAYMENT");
                return;
            }
            resolutions.save(outcome);
            workflow.request(Target.CONFIRMED, now());
        });
    }

    public int reconcileDueStock() {
        if (!settings.enabled()) { return 0; }
        List<UUID> due = workflows.findDue(now(), StockWorkflow.Phase.PENDING, StockWorkflow.Phase.RUNNING,
                PageRequest.of(0, settings.batchSize()));
        int claimed = 0;
        for (UUID id : due) {
            if (reconcileOne(id)) { claimed++; }
        }
        return claimed;
    }

    private record Claimed(UUID lease, StockReservationPort.Command command) { }

    public boolean reconcileOne(UUID orderId) {
        if (!settings.enabled()) { return false; }
        Claimed claimed = transaction.execute(tx -> {
            Order order = locked(orderId);
            StockWorkflow workflow = workflows.findById(orderId).orElse(null);
            if (workflow == null || !workflow.due(now())) { return null; }
            if (workflow.getTarget() == Target.RESERVED && order.getStatus() == OrderStatus.PENDING_STOCK
                    && !order.getExpiresAt().isAfter(now())) {
                order.expire(now());
                workflow.request(Target.RELEASED, now());
                event(order, "order.expired", "PAYMENT_TIMEOUT");
            }
            if (workflow.getAttempts() >= settings.maxAttempts()) {
                requireReview(order, workflow, "RETRY_EXHAUSTED");
                return null;
            }
            UUID lease = workflow.claim(now(), now().plus(settings.leaseDuration()));
            return new Claimed(lease, new StockReservationPort.Command(orderId, workflow.getGeneration(),
                    workflow.getTarget(), order.getItems().stream()
                    .map(item -> new StockReservationPort.Line(item.getVariantId(), item.getQuantity())).toList(),
                    order.getExpiresAt()));
        });
        if (claimed == null) { return false; }
        Result result;
        String rejectionCode = null;
        try {
            // Aucun verrou de base ni transaction ouverte pendant l'appel externe.
            result = stock.reconcile(claimed.command());
        } catch (StockReservationRejected rejected) {
            result = Result.REJECTED;
            rejectionCode = rejected.code();
        } catch (RuntimeException unavailable) {
            result = null;
        }
        Result completed = result;
        String code = rejectionCode;
        transaction.executeWithoutResult(tx -> finish(claimed, completed, code));
        return true;
    }

    private void finish(Claimed claimed, Result result, String rejectionCode) {
        Order order = locked(claimed.command().orderId());
        StockWorkflow workflow = workflows.findById(order.getId()).orElseThrow();
        if (!workflow.owns(claimed.lease(), claimed.command().generation())) { return; }
        if (result == null || result == Result.REJECTED) {
            boolean review = result == Result.REJECTED || workflow.getAttempts() >= settings.maxAttempts();
            long delay = Math.min(300, Math.multiplyExact(settings.retryDelay().toSeconds(),
                    1L << Math.min(10, workflow.getAttempts() - 1)));
            String code = result == null ? "STOCK_UNAVAILABLE"
                    : rejectionCode == null ? "STOCK_REJECTED" : rejectionCode;
            if (review) {
                requireReview(order, workflow, code);
            } else {
                workflow.failed(now().plusSeconds(delay), code, false);
            }
            return;
        }
        if (result == Result.INSUFFICIENT_STOCK) {
            if (workflow.getTarget() == Target.RELEASED) {
                workflow.failed(now(), "INVALID_RELEASE_RESPONSE", true);
                event(order, "order.stock_review_required", "INVALID_RELEASE_RESPONSE");
                return;
            }
            if (unpaid(order)) {
                order.cancel();
                event(order, "order.cancelled", "STOCK_UNAVAILABLE");
            }
            for (PaymentResolution outcome : resolutions.findByOrderId(order.getId())) {
                if (outcome.getState() == PaymentResolution.State.CONFIRMING_STOCK) {
                    compensate(order, outcome, "STOCK_CONFIRMATION_FAILED");
                }
            }
            workflow.request(Target.RELEASED, now());
            return;
        }
        switch (workflow.getTarget()) {
            case RESERVED -> {
                if (order.getStatus() != OrderStatus.PENDING_STOCK) {
                    workflow.request(Target.RELEASED, now());
                } else if (!order.getExpiresAt().isAfter(now())) {
                    order.expire(now());
                    event(order, "order.expired", "RESERVATION_AFTER_TIMEOUT");
                    workflow.request(Target.RELEASED, now());
                } else {
                    order.stockReserved();
                    workflow.done();
                    event(order, "order.stock_reserved", "RESERVED");
                }
            }
            case RELEASED -> workflow.done();
            case CONFIRMED -> {
                PaymentResolution outcome = resolutions.findByOrderId(order.getId()).stream()
                        .filter(row -> row.getState() == PaymentResolution.State.CONFIRMING_STOCK).findFirst().orElseThrow();
                order.confirmPayment(payments.findById(outcome.getPaymentId()).orElseThrow());
                outcome.complete();
                workflow.done();
                delivery.onPaid(order);
                outbox.save(new OutboxEvent(order.getId(), "order.paid", Map.of(
                        "orderId", order.getId().toString(), "reason", "STOCK_CONFIRMED",
                        "cartId", order.getCartId().toString(), "cartVersion", Long.toString(order.getCartVersion())), now()));
            }
        }
    }

    private boolean confirming(UUID orderId) {
        return resolutions.findByOrderId(orderId).stream()
                .anyMatch(row -> row.getState() == PaymentResolution.State.CONFIRMING_STOCK);
    }

    private void requireReview(Order order, StockWorkflow workflow, String reason) {
        workflow.failed(now(), reason, true);
        event(order, "order.stock_review_required", reason);
        if (workflow.getTarget() != Target.RELEASED) {
            if (unpaid(order)) {
                order.cancel();
                event(order, "order.cancelled", "STOCK_RECONCILIATION_FAILED");
            }
            for (PaymentResolution outcome : resolutions.findByOrderId(order.getId())) {
                if (outcome.getState() == PaymentResolution.State.CONFIRMING_STOCK) {
                    compensate(order, outcome, "STOCK_CONFIRMATION_UNRESOLVED");
                }
            }
            workflow.request(Target.RELEASED, now());
        }
    }

    private void requestRelease(Order order, Instant now) {
        workflows.findById(order.getId()).ifPresent(workflow -> workflow.request(Target.RELEASED, now));
    }

    private void compensate(Order order, PaymentResolution outcome, String reason) {
        if (outcome.requireCompensation(reason)) {
            resolutions.save(outcome);
            outbox.save(new OutboxEvent(order.getId(), "payment.compensation_required",
                    Map.of("paymentId", outcome.getPaymentId().toString(), "reason", reason), now()));
        }
    }

    private void event(Order order, String type, String reason) {
        outbox.save(new OutboxEvent(order.getId(), type, Map.of("orderId", order.getId().toString(), "reason", reason), now()));
    }

    private Order locked(UUID id) { return orders.lockById(id).orElseThrow(OrderLifecycleService::notFound); }
    private static CheckoutException notFound() {
        return new CheckoutException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Commande introuvable.");
    }
    private boolean unpaid(Order order) {
        return order.getStatus() == OrderStatus.PENDING_PAYMENT || order.getStatus() == OrderStatus.PENDING_STOCK;
    }
    private Instant now() { return clock.instant().truncatedTo(ChronoUnit.MICROS); }
}
