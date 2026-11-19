package fr.flowershop.orderservice.outbox;

import io.micrometer.core.instrument.MeterRegistry;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "flowershop.orders.outbox.enabled", havingValue = "true")
public class OutboxRelay {
    private static final Logger LOG = LoggerFactory.getLogger(OutboxRelay.class);
    private static final Set<String> REASONS = Set.of("CUSTOMER_REQUEST", "EXPIRED_PAYMENT", "PAYMENT_TIMEOUT",
            "UNRESERVED_PAYMENT", "LATE_PAYMENT", "LATE_OR_UNRESERVED_PAYMENT", "RETRY_EXHAUSTED", "STOCK_UNAVAILABLE",
            "STOCK_REJECTED", "INVALID_RELEASE_RESPONSE", "STOCK_CONFIRMATION_FAILED", "RESERVATION_AFTER_TIMEOUT",
            "RESERVED", "STOCK_CONFIRMED", "STOCK_RECONCILIATION_FAILED", "STOCK_CONFIRMATION_UNRESOLVED");
    private static final Set<String> STATUSES = Set.of("CREATED", "REQUIRES_ACTION", "PROCESSING", "SUCCEEDED", "FAILED",
            "CANCELLED", "PENDING", "TO_PREPARE", "PREPARING", "SHIPPED", "DELIVERED", "READY_FOR_PICKUP", "PICKED_UP", "RETURNED");
    private record Claim(UUID eventId, UUID orderId, String type, int version, Instant occurredAt,
                         String data, UUID leaseToken, int attempt) { }
    private record Envelope(UUID eventId, String eventType, int schemaVersion, UUID orderId,
                            Instant occurredAt, JsonNode data) { }

    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final OutboxPublisher publisher;
    private final ObjectMapper mapper;
    private final MeterRegistry metrics;
    private final Clock clock;
    private final String topic;
    private final int maxAttempts;
    private final int batchSize;
    private final Duration retryDelay;
    private final Duration leaseDuration;
    private final Duration sendTimeout;

    public OutboxRelay(JdbcTemplate db, PlatformTransactionManager manager, OutboxPublisher publisher,
                       ObjectMapper mapper, MeterRegistry metrics, Clock clock,
                       @Value("${flowershop.orders.outbox.topic:}") String topic,
                       @Value("${flowershop.orders.outbox.max-attempts:8}") int maxAttempts,
                       @Value("${flowershop.orders.outbox.batch-size:10}") int batchSize,
                       @Value("${flowershop.orders.outbox.retry-delay:PT10S}") Duration retryDelay,
                       @Value("${flowershop.orders.outbox.lease-duration:PT30S}") Duration leaseDuration,
                       @Value("${flowershop.orders.outbox.send-timeout:PT20S}") Duration sendTimeout) {
        if (!topic.matches("[A-Za-z0-9._-]{1,249}") || topic.equals(".") || topic.equals("..") || maxAttempts < 1 || batchSize < 1 || batchSize > 100 || retryDelay.isNegative()
                || retryDelay.isZero() || sendTimeout.isNegative() || sendTimeout.isZero()
                || leaseDuration.compareTo(sendTimeout.plusSeconds(6)) <= 0) {
            throw new IllegalArgumentException("Configuration du relais outbox invalide.");
        }
        this.db = db; this.tx = new TransactionTemplate(manager); this.publisher = publisher; this.mapper = mapper;
        this.metrics = metrics; this.clock = clock; this.topic = topic; this.maxAttempts = maxAttempts;
        this.batchSize = batchSize; this.retryDelay = retryDelay; this.leaseDuration = leaseDuration; this.sendTimeout = sendTimeout;
        metrics.gauge("orders.outbox.pending", this, relay -> relay.count(false));
        metrics.gauge("orders.outbox.blocked", this, relay -> relay.count(true));
        metrics.gauge("orders.outbox.oldest.age.seconds", this, OutboxRelay::oldestAge);
    }

    @Scheduled(fixedDelayString = "${flowershop.orders.outbox.poll-delay:5000}", initialDelayString = "${flowershop.orders.outbox.poll-delay:5000}")
    public void poll() {
        for (int i = 0; i < batchSize; i++) {
            Claim claim = claim();
            if (claim == null) { return; }
            String message;
            try {
                message = envelope(claim);
            } catch (RuntimeException invalidEvent) {
                fail(claim, "INVALID_EVENT");
                continue;
            }
            try {
                publisher.publish(topic, claim.orderId().toString(), message, sendTimeout);
                Boolean done = tx.execute(status -> db.update("""
                        UPDATE outbox_events SET published_at=GREATEST(occurred_at,clock_timestamp()),
                        lease_token=NULL,lease_until=NULL,last_error=NULL
                        WHERE id=? AND lease_token=? AND published_at IS NULL
                        """, claim.eventId(), claim.leaseToken()) == 1);
                if (Boolean.TRUE.equals(done)) { metrics.counter("orders.outbox.published").increment(); }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                fail(claim, "INTERRUPTED");
                return;
            } catch (Exception failure) {
                fail(claim, "PUBLISH_FAILED");
            }
        }
    }

    private Claim claim() {
        return tx.execute(status -> {
            Instant now = clock.instant();
            db.update("""
                    UPDATE outbox_events SET blocked_at=?,lease_token=NULL,lease_until=NULL,last_error='RETRIES_EXHAUSTED'
                    WHERE published_at IS NULL AND blocked_at IS NULL AND attempts>=?
                      AND (lease_until IS NULL OR lease_until<=?)
                    """, Timestamp.from(now), maxAttempts, Timestamp.from(now));
            var list = db.query("""
                    SELECT o.id,o.order_id,o.event_type,o.schema_version,o.occurred_at,o.payload::text,o.attempts
                    FROM outbox_events o WHERE o.published_at IS NULL AND o.blocked_at IS NULL
                      AND o.attempts < ? AND (o.next_attempt_at IS NULL OR o.next_attempt_at <= ?)
                      AND (o.lease_until IS NULL OR o.lease_until <= ?)
                      AND NOT EXISTS (SELECT 1 FROM outbox_events prior WHERE prior.order_id=o.order_id
                          AND prior.published_at IS NULL AND prior.outbox_sequence<o.outbox_sequence)
                    ORDER BY o.outbox_sequence FOR UPDATE OF o SKIP LOCKED LIMIT 1
                    """, (row, n) -> new Claim(row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                            row.getString(3), row.getInt(4), row.getTimestamp(5).toInstant(), row.getString(6),
                            UUID.randomUUID(), row.getInt(7) + 1), maxAttempts, Timestamp.from(now), Timestamp.from(now));
            if (list.isEmpty()) { return null; }
            Claim claim = list.getFirst();
            db.update("UPDATE outbox_events SET lease_token=?,lease_until=?,attempts=attempts+1,version=version+1 WHERE id=?",
                    claim.leaseToken(), Timestamp.from(now.plus(leaseDuration)), claim.eventId());
            return claim;
        });
    }

    private String envelope(Claim claim) {
        JsonNode data = mapper.readTree(claim.data());
        if (!data.isObject() || claim.version() != 1 || !claim.type().matches("[a-z][a-z0-9_.]{1,99}")) {
            throw new IllegalArgumentException("Événement outbox invalide.");
        }
        var fields = data.properties().iterator();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            if (!field.getValue().isTextual() || !safeField(field.getKey(), field.getValue().asText())) {
                throw new IllegalArgumentException("Données outbox non autorisées.");
            }
        }
        return mapper.writeValueAsString(new Envelope(claim.eventId(), claim.type(), claim.version(),
                claim.orderId(), claim.occurredAt(), data));
    }

    private static boolean safeField(String name, String value) {
        return switch (name) {
            case "orderId", "cartId", "paymentId", "refundId", "deliveryId" -> isUuid(value);
            case "cartVersion" -> value.matches("[0-9]{1,19}");
            case "status" -> STATUSES.contains(value);
            case "reason" -> REASONS.contains(value);
            default -> false;
        };
    }

    private static boolean isUuid(String value) {
        try { return UUID.fromString(value).toString().equals(value); }
        catch (IllegalArgumentException exception) { return false; }
    }

    private void fail(Claim claim, String reason) {
        tx.executeWithoutResult(status -> {
            Instant now = clock.instant();
            boolean blocked = claim.attempt() >= maxAttempts;
            int updated = db.update("""
                    UPDATE outbox_events SET lease_token=NULL,lease_until=NULL,last_error=?,next_attempt_at=?,blocked_at=?
                    WHERE id=? AND lease_token=? AND published_at IS NULL
                    """, reason, Timestamp.from(now.plus(retryDelay)), blocked ? Timestamp.from(now) : null,
                    claim.eventId(), claim.leaseToken());
            if (updated == 1) { metrics.counter("orders.outbox.failures").increment(); }
        });
        LOG.warn("Échec de publication d'un événement outbox, nouvelle tentative ou blocage enregistré.");
    }

    private double count(boolean blocked) {
        try {
            Integer value = db.queryForObject("SELECT count(*) FROM outbox_events WHERE published_at IS NULL AND blocked_at IS "
                    + (blocked ? "NOT NULL" : "NULL"), Integer.class);
            return value == null ? 0 : value;
        } catch (org.springframework.dao.DataAccessException exception) { return Double.NaN; }
    }

    private double oldestAge() {
        try {
            Double seconds = db.queryForObject("SELECT COALESCE(EXTRACT(EPOCH FROM (clock_timestamp()-min(occurred_at))),0) FROM outbox_events WHERE published_at IS NULL", Double.class);
            return seconds == null ? 0 : Math.max(0, seconds);
        } catch (org.springframework.dao.DataAccessException exception) { return Double.NaN; }
    }
}
