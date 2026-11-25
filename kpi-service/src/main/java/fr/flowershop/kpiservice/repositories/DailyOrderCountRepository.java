package fr.flowershop.kpiservice.repositories;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;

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
}