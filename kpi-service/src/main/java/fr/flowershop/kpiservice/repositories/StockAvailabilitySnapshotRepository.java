package fr.flowershop.kpiservice.repositories;

import fr.flowershop.kpiservice.models.StockAvailabilitySnapshot;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.OffsetDateTime;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import org.springframework.data.jpa.repository.Query;

public interface StockAvailabilitySnapshotRepository extends JpaRepository<StockAvailabilitySnapshot, Instant> {

    @Modifying
    @Query(value = """
        INSERT INTO stock_availability_snapshots (slot_start, observed_at)
        VALUES (:slotStart, :observedAt)
        ON CONFLICT (slot_start) DO UPDATE
        SET observed_at = EXCLUDED.observed_at
        WHERE stock_availability_snapshots.observed_at <= EXCLUDED.observed_at
        """, nativeQuery = true)
    int upsertSnapshot(
            @Param("slotStart") OffsetDateTime slotStart,
            @Param("observedAt") OffsetDateTime observedAt);

    @Query(value = """
        SELECT s.slot_start AS "slotStart",
               s.observed_at AS "observedAt",
               o.state AS "state",
               o.quantity AS "quantity"
        FROM stock_availability_snapshots s
        LEFT JOIN variant_stock_observations o
          ON o.slot_start = s.slot_start AND o.variant_id = :variantId
        WHERE s.slot_start >= :from AND s.slot_start < :before
        ORDER BY s.slot_start
        """, nativeQuery = true)
    List<VariantHistoryRow> findVariantHistory(
            @Param("variantId") UUID variantId,
            @Param("from") OffsetDateTime from,
            @Param("before") OffsetDateTime before);

    interface VariantHistoryRow {
        Instant getSlotStart();
        Instant getObservedAt();
        String getState();
        Integer getQuantity();
    }

}