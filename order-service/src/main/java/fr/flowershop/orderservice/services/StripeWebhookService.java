package fr.flowershop.orderservice.services;

import fr.flowershop.orderservice.models.*;
import fr.flowershop.orderservice.repositories.*;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Service
public class StripeWebhookService {
    private record Transition(String remote, PaymentStatus local) { }
    private static final Map<String, Transition> TYPES = Map.of(
            "payment_intent.succeeded", new Transition("succeeded", PaymentStatus.SUCCEEDED),
            "payment_intent.processing", new Transition("processing", PaymentStatus.PROCESSING),
            "payment_intent.requires_action", new Transition("requires_action", PaymentStatus.REQUIRES_ACTION),
            "payment_intent.payment_failed", new Transition("requires_payment_method", PaymentStatus.FAILED),
            "payment_intent.canceled", new Transition("canceled", PaymentStatus.CANCELLED));

    private final JdbcTemplate db;
    private final PaymentRepository payments;
    private final OrderRepository orders;
    private final OrderLifecycleService lifecycle;
    private final OutboxEventRepository outbox;
    private final Clock clock;
    private final io.micrometer.core.instrument.MeterRegistry metrics;
    private final org.springframework.beans.factory.ObjectProvider<StripeRefundEvents> refundEvents;

    public StripeWebhookService(JdbcTemplate db, PaymentRepository payments, OrderRepository orders,
                                OrderLifecycleService lifecycle, OutboxEventRepository outbox, Clock clock,
                                org.springframework.beans.factory.ObjectProvider<StripeRefundEvents> refundEvents,
                                io.micrometer.core.instrument.MeterRegistry metrics) {
        this.db = db;
        this.payments = payments;
        this.orders = orders;
        this.lifecycle = lifecycle;
        this.outbox = outbox;
        this.clock = clock;
        this.refundEvents = refundEvents;
        this.metrics = metrics;
    }

    @Transactional
    public void process(JsonNode event) {
        if (event == null || !event.isObject()) { throw invalid(); }
        String id = event.path("id").asText("");
        String type = event.path("type").asText("");
        if (!id.matches("evt_[A-Za-z0-9_-]{1,251}") || type.isBlank() || !"event".equals(event.path("object").asText(""))) {
            throw invalid();
        }
        if (type.equals("refund.created") || type.equals("refund.updated") || type.equals("refund.failed")) {
            StripeRefundEvents handler = refundEvents.getIfAvailable();
            if (handler != null) { handler.process(event); }
            return;
        }
        Transition transition = TYPES.get(type);
        if (transition == null) { return; }
        JsonNode obj = event.path("data").path("object");
        String intent = obj.path("id").asText("");
        if (!intent.matches("pi_[A-Za-z0-9_-]{1,252}")) { throw invalid(); }

        db.update("""
                INSERT INTO stripe_events(event_id,event_type,stripe_object_id,received_at)
                VALUES (?,?,?,CURRENT_TIMESTAMP) ON CONFLICT (event_id) DO NOTHING
                """, id, type, intent);
        Boolean done = db.queryForObject("""
                SELECT processed_at IS NOT NULL FROM stripe_events
                WHERE event_id=? AND event_type=? AND stripe_object_id=? FOR UPDATE
                """, Boolean.class, id, type, intent);
        if (Boolean.TRUE.equals(done)) { return; }
        // Lookup by the Stripe ID attached in #65, then lock Order before reading mutable payment state.
        var owners = db.queryForList("SELECT order_id FROM payments WHERE stripe_intent_id=?", UUID.class, intent);
        if (owners.isEmpty()) { review(id, "UNKNOWN_INTENT"); return; }
        Order order = orders.lockById(owners.getFirst()).orElseThrow();
        Payment payment = payments.findByStripeIntentId(intent).orElseThrow();
        var metadata = obj.path("metadata");
        if (!event.path("livemode").isBoolean() || event.get("livemode").asBoolean()
                || !obj.path("livemode").isBoolean() || obj.get("livemode").asBoolean()
                || !"payment_intent".equals(obj.path("object").asText(""))
                || !transition.remote().equals(obj.path("status").asText(""))
                || !order.getId().toString().equals(metadata.path("orderId").asText(""))
                || !payment.getId().toString().equals(metadata.path("paymentId").asText(""))
                || order.getTotalCents() != payment.getAmountCents() || !order.getCurrency().equals(payment.getCurrency())
                || !payment.getCurrency().equals(obj.path("currency").asText(""))
                || !amountEquals(obj.path("amount"), payment.getAmountCents())
                || transition.local() == PaymentStatus.SUCCEEDED && !amountEquals(obj.path("amount_received"), payment.getAmountCents())) {
            review(id, "INTENT_MISMATCH"); return;
        }
        long created = event.path("created").asLong(-1);
        if (!event.path("created").isIntegralNumber() || created < payment.getCreatedAt().getEpochSecond()
                || created > clock.instant().plusSeconds(300).getEpochSecond()) {
            review(id, "EVENT_TIME"); return;
        }
        PaymentStatus next = transition.local();
        PaymentStatus current = payment.getStatus();
        if (current == PaymentStatus.SUCCEEDED || current == PaymentStatus.CANCELLED) {
            if (current != next && (next == PaymentStatus.SUCCEEDED || next == PaymentStatus.CANCELLED)) {
                review(id, "TERMINAL_CONFLICT"); return;
            }
        } else {
            Long previous = db.queryForObject("SELECT stripe_event_second FROM payments WHERE id=?", Long.class, payment.getId());
            boolean terminal = next == PaymentStatus.SUCCEEDED || next == PaymentStatus.CANCELLED;
            if (!terminal && previous != null && created == previous && current != next) {
                review(id, "AMBIGUOUS_ORDER"); return;
            }
            if (terminal || previous == null || created >= previous) {
                payment.applyVerifiedStatus(next);
                db.update("UPDATE payments SET stripe_event_second=? WHERE id=?", created, payment.getId());
                if (next == PaymentStatus.SUCCEEDED) {
                    Instant paidAt = Instant.ofEpochSecond(created);
                    lifecycle.recordVerifiedPayment(payment.getId(), paidAt.isBefore(payment.getCreatedAt())
                            ? payment.getCreatedAt() : paidAt);
                }
                if (current != next) {
                    org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                            new org.springframework.transaction.support.TransactionSynchronization() {
                                @Override public void afterCommit() {
                                    metrics.counter("orders.payment.transitions", "status", next.name()).increment();
                                }
                            });
                    outbox.save(new OutboxEvent(order.getId(), "payment." + next.name().toLowerCase(java.util.Locale.ROOT),
                            Map.of("paymentId", payment.getId().toString(), "status", next.name()), clock.instant()));
                }
            }
        }
        db.update("UPDATE stripe_events SET processed_at=GREATEST(received_at,clock_timestamp()), review_reason=NULL WHERE event_id=?", id);
    }

    private static boolean amountEquals(JsonNode node, long expected) {
        return node.isIntegralNumber() && node.canConvertToLong() && node.asLong() == expected;
    }

    private void review(String id, String reason) {
        db.update("UPDATE stripe_events SET review_reason=? WHERE event_id=?", reason, id);
    }

    private static CheckoutException invalid() {
        return new CheckoutException(HttpStatus.BAD_REQUEST, "INVALID_STRIPE_EVENT", "Événement Stripe invalide.");
    }
}
