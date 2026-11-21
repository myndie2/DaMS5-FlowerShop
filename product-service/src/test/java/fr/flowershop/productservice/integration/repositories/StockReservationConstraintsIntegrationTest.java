package fr.flowershop.productservice.integration.repositories;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.models.StockReservation;
import fr.flowershop.productservice.models.StockReservationItem;
import fr.flowershop.productservice.models.StockReservationItemId;
import fr.flowershop.productservice.models.StockReservationStatus;
import fr.flowershop.productservice.support.PostgresTestSupport;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@Transactional
@Tag("integration")
class StockReservationConstraintsIntegrationTest extends PostgresTestSupport {

    private static final String FINGERPRINT = "a".repeat(64);
    private static final OffsetDateTime CREATED_AT =
            OffsetDateTime.parse("2026-11-18T10:00:00Z");
    private static final OffsetDateTime EXPIRES_AT =
            OffsetDateTime.parse("2026-11-18T10:15:00Z");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    private UUID variantId;

    @BeforeEach
    void setUp() {
        UUID vatId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO vats (vat_id, label, rate, country) VALUES (?, 'TVA 20%', 20.00, 'FR')",
                vatId
        );

        UUID productId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO products (product_id, vat_id, active) VALUES (?, ?, true)",
                productId,
                vatId
        );

        variantId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, ?)",
                variantId,
                productId,
                "RESERVATION-" + variantId.toString().substring(0, 8).toUpperCase()
        );
    }

    @Test
    void mapsReservationAndItemWithScalarIdentifiers() {
        UUID orderId = UUID.randomUUID();
        Instant createdAt = CREATED_AT.toInstant();
        Instant expiresAt = EXPIRES_AT.toInstant();

        StockReservation reservation = new StockReservation(
                orderId,
                StockReservationStatus.RESERVED,
                FINGERPRINT,
                createdAt,
                expiresAt,
                createdAt
        );
        entityManager.persist(reservation);
        entityManager.flush();

        StockReservationItem item = new StockReservationItem(orderId, variantId, 3);
        entityManager.persist(item);
        entityManager.flush();
        entityManager.clear();

        StockReservation storedReservation = entityManager.find(StockReservation.class, orderId);
        StockReservationItem storedItem = entityManager.find(
                StockReservationItem.class,
                new StockReservationItemId(orderId, variantId)
        );

        assertEquals(StockReservationStatus.RESERVED, storedReservation.getStatus());
        assertEquals(FINGERPRINT, storedReservation.getRequestFingerprint());
        assertEquals(createdAt, storedReservation.getCreatedAt());
        assertEquals(expiresAt, storedReservation.getExpiresAt());
        assertEquals(0L, storedReservation.getVersion());
        assertEquals(3, storedItem.getQuantity());
        assertEquals(orderId, storedItem.getId().getOrderId());
        assertEquals(variantId, storedItem.getId().getVariantId());
    }

    @Test
    void rejectsUnknownStatus() {
        assertThrows(DataIntegrityViolationException.class, () -> insertReservation(
                UUID.randomUUID(),
                "PENDING",
                FINGERPRINT,
                CREATED_AT,
                EXPIRES_AT,
                CREATED_AT,
                null,
                null,
                null,
                null,
                null,
                0L
        ));
    }

    @Test
    void rejectsMalformedRequestFingerprint() {
        assertThrows(DataIntegrityViolationException.class, () -> insertReservation(
                UUID.randomUUID(),
                "RESERVED",
                "not-a-sha-256-fingerprint",
                CREATED_AT,
                EXPIRES_AT,
                CREATED_AT,
                null,
                null,
                null,
                null,
                null,
                0L
        ));
    }

    @Test
    void rejectsExpirationAtCreationTime() {
        assertThrows(DataIntegrityViolationException.class, () -> insertReservation(
                UUID.randomUUID(),
                "RESERVED",
                FINGERPRINT,
                CREATED_AT,
                CREATED_AT,
                CREATED_AT,
                null,
                null,
                null,
                null,
                null,
                0L
        ));
    }

    @Test
    void rejectsConfirmedStatusWithoutConfirmedTimestamp() {
        assertThrows(DataIntegrityViolationException.class, () -> insertReservation(
                UUID.randomUUID(),
                "CONFIRMED",
                FINGERPRINT,
                CREATED_AT,
                EXPIRES_AT,
                CREATED_AT,
                null,
                null,
                null,
                null,
                null,
                0L
        ));
    }

    @Test
    void rejectsRejectedStatusWithoutFailureCode() {
        assertThrows(DataIntegrityViolationException.class, () -> insertReservation(
                UUID.randomUUID(),
                "REJECTED",
                FINGERPRINT,
                CREATED_AT,
                EXPIRES_AT,
                CREATED_AT,
                null,
                null,
                null,
                CREATED_AT,
                null,
                0L
        ));
    }

    @Test
    void rejectsFailureCodeOutsideRejectedStatus() {
        assertThrows(DataIntegrityViolationException.class, () -> insertReservation(
                UUID.randomUUID(),
                "RESERVED",
                FINGERPRINT,
                CREATED_AT,
                EXPIRES_AT,
                CREATED_AT,
                null,
                null,
                null,
                null,
                "INSUFFICIENT_STOCK",
                0L
        ));
    }

    @Test
    void rejectsExpiredTimestampBeforeExpiration() {
        assertThrows(DataIntegrityViolationException.class, () -> insertReservation(
                UUID.randomUUID(),
                "EXPIRED",
                FINGERPRINT,
                CREATED_AT,
                EXPIRES_AT,
                CREATED_AT,
                null,
                null,
                CREATED_AT.plusMinutes(1),
                null,
                null,
                0L
        ));
    }

    @Test
    void rejectsUpdatedTimestampBeforeTerminalTimestamp() {
        assertThrows(DataIntegrityViolationException.class, () -> insertReservation(
                UUID.randomUUID(),
                "RELEASED",
                FINGERPRINT,
                CREATED_AT,
                EXPIRES_AT,
                CREATED_AT.plusMinutes(1),
                null,
                CREATED_AT.plusMinutes(2),
                null,
                null,
                null,
                0L
        ));
    }

    @Test
    void rejectsNegativeVersion() {
        assertThrows(DataIntegrityViolationException.class, () -> insertReservation(
                UUID.randomUUID(),
                "RESERVED",
                FINGERPRINT,
                CREATED_AT,
                EXPIRES_AT,
                CREATED_AT,
                null,
                null,
                null,
                null,
                null,
                -1L
        ));
    }

    @Test
    void rejectsNonPositiveItemQuantity() {
        UUID orderId = insertReservedReservation();

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO stock_reservation_items (order_id, variant_id, quantity) VALUES (?, ?, 0)",
                orderId,
                variantId
        ));
    }

    @Test
    void rejectsItemForUnknownVariant() {
        UUID orderId = insertReservedReservation();

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO stock_reservation_items (order_id, variant_id, quantity) VALUES (?, ?, 1)",
                orderId,
                UUID.randomUUID()
        ));
    }

    @Test
    void createsExpirationAndVariantIndexes() {
        String expirationIndex = findIndexDefinition(
                "idx_stock_reservations_reserved_expires_at"
        );
        String variantIndex = findIndexDefinition(
                "idx_stock_reservation_items_variant_id"
        );

        assertThat(expirationIndex)
                .contains("expires_at", "order_id", "WHERE", "RESERVED");
        assertThat(variantIndex).contains("variant_id");
    }

    private UUID insertReservedReservation() {
        UUID orderId = UUID.randomUUID();
        insertReservation(
                orderId,
                "RESERVED",
                FINGERPRINT,
                CREATED_AT,
                EXPIRES_AT,
                CREATED_AT,
                null,
                null,
                null,
                null,
                null,
                0L
        );
        return orderId;
    }

    private void insertReservation(
            UUID orderId,
            String status,
            String fingerprint,
            OffsetDateTime createdAt,
            OffsetDateTime expiresAt,
            OffsetDateTime updatedAt,
            OffsetDateTime confirmedAt,
            OffsetDateTime releasedAt,
            OffsetDateTime expiredAt,
            OffsetDateTime rejectedAt,
            String failureCode,
            long version
    ) {
        jdbcTemplate.update(
                """
                INSERT INTO stock_reservations (
                    order_id, status, request_fingerprint, created_at, expires_at, updated_at,
                    confirmed_at, released_at, expired_at, rejected_at, failure_code, version
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                orderId,
                status,
                fingerprint,
                createdAt,
                expiresAt,
                updatedAt,
                confirmedAt,
                releasedAt,
                expiredAt,
                rejectedAt,
                failureCode,
                version
        );
    }

    private String findIndexDefinition(String indexName) {
        return jdbcTemplate.queryForObject(
                "SELECT indexdef FROM pg_indexes WHERE schemaname = current_schema() AND indexname = ?",
                String.class,
                indexName
        );
    }
}
