package fr.flowershop.kpiservice.repositories;

import fr.flowershop.kpiservice.models.DailyAverageBasketSnapshot;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DailyAverageBasketRepository
        extends JpaRepository<DailyAverageBasketSnapshot, LocalDate> {

    @Modifying
    @Query(value = """
            INSERT INTO daily_average_basket_snapshots (business_date, refreshed_at)
            VALUES (:date, :refreshedAt)
            ON CONFLICT (business_date) DO UPDATE
            SET refreshed_at = EXCLUDED.refreshed_at
            WHERE daily_average_basket_snapshots.refreshed_at <= EXCLUDED.refreshed_at
            """, nativeQuery = true)
    int upsertSnapshot(
            @Param("date") LocalDate date,
            @Param("refreshedAt") OffsetDateTime refreshedAt);
}