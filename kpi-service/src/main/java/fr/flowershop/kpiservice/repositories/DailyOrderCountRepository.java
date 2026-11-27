package fr.flowershop.kpiservice.repositories;

import fr.flowershop.kpiservice.models.DailyOrderCount;
import fr.flowershop.kpiservice.models.DailyOrderCountId;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DailyOrderCountRepository
        extends JpaRepository<DailyOrderCount, DailyOrderCountId> {

    List<DailyOrderCount> findById_BusinessDateBetweenOrderById_BusinessDateAscId_StatusAsc(
            LocalDate from, LocalDate to);

    @Modifying
    @Query(value = """
            INSERT INTO daily_order_counts
                (business_date, order_status, order_count, refreshed_at)
            VALUES (:date, :status, :count, :refreshedAt)
            ON CONFLICT (business_date, order_status) DO UPDATE
            SET order_count = EXCLUDED.order_count,
                refreshed_at = EXCLUDED.refreshed_at
            WHERE daily_order_counts.refreshed_at <= EXCLUDED.refreshed_at
            """, nativeQuery = true)
    void upsert(
            @Param("date") LocalDate date,
            @Param("status") String status,
            @Param("count") long count,
            @Param("refreshedAt") OffsetDateTime refreshedAt);
}