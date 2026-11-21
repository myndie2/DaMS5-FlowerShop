package fr.flowershop.orderservice.services;

import fr.flowershop.orderservice.models.*;
import fr.flowershop.orderservice.repositories.*;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

@Service
@ConditionalOnProperty(name = "flowershop.orders.refunds-enabled", havingValue = "true")
public class StripeRefundEvents {
    private final JdbcTemplate db;
    private final OrderRepository orders;
    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final OutboxEventRepository outbox;
    private final Clock clock;

    public StripeRefundEvents(JdbcTemplate db, OrderRepository orders, PaymentRepository payments,
                              RefundRepository refunds, OutboxEventRepository outbox, Clock clock) {
        this.db = db; this.orders = orders; this.payments = payments; this.refunds = refunds;
        this.outbox = outbox; this.clock = clock;
    }

    public void process(JsonNode event) {
        String eventId = event.path("id").asText("");
        String type = event.path("type").asText("");
        JsonNode object = event.path("data").path("object");
        String remoteId = object.path("id").asText("");
        String intent = object.path("payment_intent").asText("");
        if (!remoteId.matches("re_[A-Za-z0-9_-]{1,252}") || !intent.matches("pi_[A-Za-z0-9_-]{1,252}")) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "INVALID_STRIPE_EVENT", "Événement Stripe invalide.");
        }
        db.update("INSERT INTO stripe_events(event_id,event_type,stripe_object_id,received_at) VALUES (?,?,?,CURRENT_TIMESTAMP) ON CONFLICT (event_id) DO NOTHING", eventId, type, remoteId);
        Boolean done = db.queryForObject("SELECT processed_at IS NOT NULL FROM stripe_events WHERE event_id=? AND event_type=? AND stripe_object_id=? FOR UPDATE", Boolean.class, eventId, type, remoteId);
        if (Boolean.TRUE.equals(done)) { return; }
        var reference = payments.findByStripeIntentId(intent);
        if (reference.isEmpty()) { review(eventId, "UNKNOWN_INTENT"); return; }
        orders.lockById(reference.get().getOrderId()).orElseThrow();
        Payment payment = payments.findById(reference.get().getId()).orElseThrow();
        long amount = object.path("amount").asLong(-1);
        long created = event.path("created").asLong(-1);
        if (!event.path("livemode").isBoolean() || event.path("livemode").asBoolean()
                || !"refund".equals(object.path("object").asText()) || !object.path("amount").isIntegralNumber()
                || amount <= 0 || amount > payment.getAmountCents() || !payment.getCurrency().equals(object.path("currency").asText())
                || payment.getStatus() != PaymentStatus.SUCCEEDED || !event.path("created").isIntegralNumber()
                || created < payment.getCreatedAt().getEpochSecond() || created > clock.instant().plusSeconds(300).getEpochSecond()) {
            review(eventId, "REFUND_MISMATCH"); return;
        }
        String remoteStatus = object.path("status").asText("");
        RefundStatus next = switch (remoteStatus) {
            case "pending", "requires_action" -> RefundStatus.PENDING;
            case "succeeded" -> RefundStatus.SUCCEEDED;
            case "failed" -> RefundStatus.FAILED;
            case "canceled" -> RefundStatus.CANCELLED;
            default -> null;
        };
        if (next == null) { review(eventId, "REFUND_STATUS"); return; }
        Refund refund = refunds.findByStripeRefundId(remoteId).orElse(null);
        String metadataId = object.path("metadata").path("refundId").asText("");
        if (refund == null && !metadataId.isBlank()) {
            try { refund = refunds.findById(UUID.fromString(metadataId)).orElse(null); }
            catch (IllegalArgumentException ignored) { review(eventId, "REFUND_MISMATCH"); return; }
            if (refund == null || refund.getReviewStatus() != RefundReviewStatus.APPROVED) {
                review(eventId, "UNKNOWN_REFUND"); return;
            }
        }
        if (refund == null) {
            refund = refunds.saveAndFlush(Refund.observedFromStripe(payment, remoteId, amount, clock.instant()));
        } else if (!refund.getPaymentId().equals(payment.getId()) || refund.getAmountCents() != amount
                || refund.getStripeRefundId() != null && !refund.getStripeRefundId().equals(remoteId)) {
            review(eventId, "REFUND_MISMATCH"); return;
        }
        if (!metadataId.isBlank() && !metadataId.equals(refund.getId().toString())) {
            review(eventId, "REFUND_MISMATCH"); return;
        }
        refund.attachStripeRefund(remoteId);
        Long previous = db.queryForObject("SELECT stripe_event_second FROM refunds WHERE id=?", Long.class, refund.getId());
        RefundStatus old = refund.getStatus();
        if (previous != null && created < previous) { finish(eventId); return; }
        if (old != RefundStatus.PENDING && old != next) {
            if (old == RefundStatus.SUCCEEDED && next == RefundStatus.FAILED && previous != null && created > previous) {
                refund.applyLaterStripeStatus(next);
            } else {
                review(eventId, "TERMINAL_CONFLICT"); return;
            }
        } else {
            refund.applyVerifiedStatus(next);
        }
        db.update("UPDATE refunds SET stripe_event_second=? WHERE id=?", created, refund.getId());
        if (old != next) {
            outbox.save(new OutboxEvent(payment.getOrderId(), "refund." + next.name().toLowerCase(java.util.Locale.ROOT),
                    Map.of("refundId", refund.getId().toString()), clock.instant()));
        }
        finish(eventId);
    }

    private void review(String id, String reason) { db.update("UPDATE stripe_events SET review_reason=? WHERE event_id=?", reason, id); }
    private void finish(String id) { db.update("UPDATE stripe_events SET processed_at=GREATEST(received_at,clock_timestamp()), review_reason=NULL WHERE event_id=?", id); }
}
