package fr.flowershop.kpiservice.repositories;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.time.OffsetDateTime;
import java.util.List;

import fr.flowershop.kpiservice.models.DailyOrderCount;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class DailyOrderCountRepository {

    private final JdbcTemplate jdbcTemplate;

    public DailyOrderCountRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public void saveSnapshot(LocalDate date, Map<String, Long> counts, Instant refreshedAt) {
        var timestamp = refreshedAt.atOffset(ZoneOffset.UTC);

        counts.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> jdbcTemplate.update("""
                        INSERT INTO daily_order_counts
                            (business_date, order_status, order_count, refreshed_at)
                        VALUES (?, ?, ?, ?)
                        ON CONFLICT (business_date, order_status) DO UPDATE
                        SET order_count = EXCLUDED.order_count,
                            refreshed_at = EXCLUDED.refreshed_at
                        WHERE daily_order_counts.refreshed_at <= EXCLUDED.refreshed_at
                        """, date, entry.getKey(), entry.getValue(), timestamp));
    }

    public List<DailyOrderCount> findByDateRange(LocalDate from, LocalDate to) {
        return jdbcTemplate.query("""
            SELECT business_date, order_status, order_count, refreshed_at
            FROM daily_order_counts
            WHERE business_date >= ? AND business_date <= ?
            ORDER BY business_date, order_status
            """,
                (result, rowNumber) -> new DailyOrderCount(
                        result.getObject("business_date", LocalDate.class),
                        result.getString("order_status"),
                        result.getLong("order_count"),
                        result.getObject("refreshed_at", OffsetDateTime.class).toInstant()
                ),
                from, to);
    }
}