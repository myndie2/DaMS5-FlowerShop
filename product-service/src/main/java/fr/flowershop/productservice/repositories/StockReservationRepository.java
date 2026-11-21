package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.StockReservation;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StockReservationRepository extends JpaRepository<StockReservation, UUID> {

    @Modifying
    @Query(value = """
            INSERT INTO stock_reservations (
                order_id, status, request_fingerprint, created_at, expires_at, updated_at, version
            ) VALUES (
                :orderId, 'RESERVED', :requestFingerprint, :createdAt, :expiresAt, :createdAt, 0
            )
            ON CONFLICT (order_id) DO NOTHING
            """, nativeQuery = true)
    int insertReservedIfAbsent(
            @Param("orderId") UUID orderId,
            @Param("requestFingerprint") String requestFingerprint,
            @Param("createdAt") Instant createdAt,
            @Param("expiresAt") Instant expiresAt
    );

    Optional<StockReservation> findByOrderId(UUID orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT reservation FROM StockReservation reservation
            WHERE reservation.orderId = :orderId
            """)
    Optional<StockReservation> findByOrderIdForUpdate(
            @Param("orderId") UUID orderId
    );

    @Query(value = """
            SELECT *
            FROM stock_reservations
            WHERE status = 'RESERVED'
              AND expires_at <= :expiredBefore
            ORDER BY expires_at ASC, order_id ASC
            """, nativeQuery = true)
    List<StockReservation> findExpiredReserved(
            @Param("expiredBefore") Instant expiredBefore
    );

    @Query(value = """
            SELECT *
            FROM stock_reservations
            WHERE status = 'RESERVED'
              AND expires_at <= :expiredBefore
            ORDER BY expires_at ASC, order_id ASC
            FOR UPDATE SKIP LOCKED
            LIMIT :batchSize
            """, nativeQuery = true)
    List<StockReservation> findExpiredReservedForUpdate(
            @Param("expiredBefore") Instant expiredBefore,
            @Param("batchSize") int batchSize
    );
}
