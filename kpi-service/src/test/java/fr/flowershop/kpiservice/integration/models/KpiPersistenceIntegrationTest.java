package fr.flowershop.kpiservice.integration.models;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import fr.flowershop.kpiservice.clients.OrderKpiClient;
import fr.flowershop.kpiservice.repositories.DailyOrderCountRepository;
import fr.flowershop.kpiservice.services.DailyOrderCountCollector;
import fr.flowershop.kpiservice.services.DailyOrderKpiService;
import java.time.Instant;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.Map;



@SpringBootTest(properties = "spring.cloud.config.enabled=false")
@Testcontainers
class KpiPersistenceIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.6");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DailyOrderCountRepository dailyOrderCountRepository;

    @Autowired
    private DailyOrderKpiService dailyOrderKpiService;

    @Test
    void createsDailyOrderCountsOnAnEmptyDatabase() {
        String tableName = jdbcTemplate.queryForObject(
                "SELECT to_regclass('public.daily_order_counts')::text",
                String.class
        );

        assertEquals("daily_order_counts", tableName);
    }

    @Test
    void savesFiveZeroCountsForTheShortDayInParis() {
        LocalDate date = LocalDate.of(2026, 3, 29);
        Instant from = Instant.parse("2026-03-28T23:00:00Z");
        Instant before = Instant.parse("2026-03-29T22:00:00Z");

        OrderKpiClient orderClient = mock(OrderKpiClient.class);
        var collector = new DailyOrderCountCollector(
                orderClient, dailyOrderCountRepository, "Europe/Paris");

        collector.collect(date);

        verify(orderClient, times(5)).countOrders(eq(from), eq(before), anyString());
        assertEquals(5, readSnapshot(date).size());
        assertEquals(5L, jdbcTemplate.queryForObject("""
            SELECT COUNT(*) FROM daily_order_counts
            WHERE business_date = ? AND order_count = 0
            """, Long.class, date).longValue());
        assertEquals(1L, jdbcTemplate.queryForObject("""
            SELECT COUNT(DISTINCT refreshed_at) FROM daily_order_counts
            WHERE business_date = ?
            """, Long.class, date).longValue());
    }

    @Test
    void refreshesWithoutDuplicatesAndKeepsTheSnapshotOnPartialFailure() {
        LocalDate date = LocalDate.of(2026, 11, 23);
        Instant from = Instant.parse("2026-11-22T23:00:00Z");
        Instant before = Instant.parse("2026-11-23T23:00:00Z");

        OrderKpiClient orderClient = mock(OrderKpiClient.class);
        var collector = new DailyOrderCountCollector(
                orderClient, dailyOrderCountRepository, "Europe/Paris");

        when(orderClient.countOrders(from, before, "PAID")).thenReturn(2L);
        collector.collect(date);

        when(orderClient.countOrders(from, before, "PAID")).thenReturn(3L);
        collector.collect(date);

        var lastSnapshot = readSnapshot(date);
        assertEquals(5, lastSnapshot.size());
        assertEquals(3L, jdbcTemplate.queryForObject("""
            SELECT order_count FROM daily_order_counts
            WHERE business_date = ? AND order_status = 'PAID'
            """, Long.class, date).longValue());

        when(orderClient.countOrders(from, before, "PAID")).thenReturn(4L);
        when(orderClient.countOrders(from, before, "EXPIRED"))
                .thenThrow(new IllegalStateException("OrderService indisponible"));

        assertThrows(IllegalStateException.class, () -> collector.collect(date));
        assertEquals(lastSnapshot, readSnapshot(date));
    }

    @Test
    void readsTheUpdatedKpisForTheOriginalOrderDate() {
        LocalDate date = LocalDate.of(2026, 11, 16);
        Instant firstRefresh = Instant.parse("2026-11-16T10:00:00Z");
        Instant secondRefresh = Instant.parse("2026-11-17T10:00:00Z");

        dailyOrderCountRepository.saveSnapshot(date, Map.of(
                "PAID", 12L,
                "EXPIRED", 3L,
                "PENDING_PAYMENT", 5L,
                "PENDING_STOCK", 0L,
                "CANCELLED", 0L
        ), firstRefresh);

        var first = dailyOrderKpiService.findByDateRange(date, date).getFirst();
        assertEquals(Long.valueOf(20), first.totalOrders());
        assertEquals(new BigDecimal("60.00"), first.paymentRatePercent());
        assertEquals(new BigDecimal("15.00"), first.expirationRatePercent());
        assertEquals(firstRefresh, first.refreshedAt());

        dailyOrderCountRepository.saveSnapshot(date, Map.of(
                "PAID", 13L,
                "EXPIRED", 3L,
                "PENDING_PAYMENT", 4L,
                "PENDING_STOCK", 0L,
                "CANCELLED", 0L
        ), secondRefresh);

        var updated = dailyOrderKpiService.findByDateRange(date, date).getFirst();
        assertEquals(date, updated.businessDate());
        assertEquals(Long.valueOf(20), updated.totalOrders());
        assertEquals(Long.valueOf(13), updated.countsByStatus().get("PAID"));
        assertEquals(new BigDecimal("65.00"), updated.paymentRatePercent());
        assertEquals(secondRefresh, updated.refreshedAt());
    }

    private java.util.List<java.util.Map<String, Object>> readSnapshot(LocalDate date) {
        return jdbcTemplate.queryForList("""
            SELECT order_status, order_count, refreshed_at
            FROM daily_order_counts
            WHERE business_date = ?
            ORDER BY order_status
            """, date);
    }
}