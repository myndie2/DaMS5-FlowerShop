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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.flowershop.kpiservice.clients.OrderKpiClient;
import fr.flowershop.kpiservice.services.DailyOrderCountCollector;
import fr.flowershop.kpiservice.services.DailyOrderCountSnapshotService;
import fr.flowershop.kpiservice.services.DailyOrderKpiService;
import fr.flowershop.kpiservice.dto.DailyAverageBasket;
import fr.flowershop.kpiservice.services.DailyAverageBasketSnapshotService;
import fr.flowershop.kpiservice.dto.DailySalesRanking;
import fr.flowershop.kpiservice.dto.DailySalesRanking.ProductSales;
import fr.flowershop.kpiservice.dto.DailySalesRanking.VariantSales;
import fr.flowershop.kpiservice.services.DailySalesSnapshotService;
import fr.flowershop.kpiservice.dto.VariantStockObservation;
import fr.flowershop.kpiservice.models.VariantStockState;
import fr.flowershop.kpiservice.services.StockAvailabilitySnapshotService;
import fr.flowershop.kpiservice.services.StockAvailabilityHistoryService;
import java.util.List;
import java.util.UUID;
import java.time.Instant;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.Map;
import java.time.ZoneOffset;

@SpringBootTest(properties = "spring.cloud.config.enabled=false")
@Testcontainers
class KpiPersistenceIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.6");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DailyOrderCountSnapshotService dailyOrderCountSnapshotService;

    @Autowired
    private DailyAverageBasketSnapshotService dailyAverageBasketSnapshotService;

    @Autowired
    private DailyOrderKpiService dailyOrderKpiService;

    @Autowired
    private DailySalesSnapshotService dailySalesSnapshotService;

    @Autowired
    private StockAvailabilitySnapshotService stockAvailabilitySnapshotService;

    @Autowired
    private StockAvailabilityHistoryService stockAvailabilityHistoryService;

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
                orderClient, dailyOrderCountSnapshotService, "Europe/Paris");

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
                orderClient, dailyOrderCountSnapshotService, "Europe/Paris");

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

        dailyOrderCountSnapshotService.saveSnapshot(date, Map.of(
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

        dailyOrderCountSnapshotService.saveSnapshot(date, Map.of(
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

    @Test
    void replacesBasketTotalsAndKeepsTheDateWhenTheNewSnapshotIsEmpty() {
        LocalDate date = LocalDate.of(2026, 11, 24);

        dailyAverageBasketSnapshotService.saveSnapshot(date, List.of(
                new DailyAverageBasket(date, "EUR", 2, 8000, 4000),
                new DailyAverageBasket(date, "USD", 1, 2500, 2500)
        ), Instant.parse("2026-11-25T10:00:00Z"));

        var result = dailyAverageBasketSnapshotService.findByDate(date);

        assertEquals(Instant.parse("2026-11-25T10:00:00Z"), result.refreshedAt());
        assertEquals(List.of(
                new DailyAverageBasket(date, "EUR", 2, 8000, 4000),
                new DailyAverageBasket(date, "USD", 1, 2500, 2500)
        ), result.baskets());

        assertEquals(List.of("EUR", "USD"), jdbcTemplate.queryForList("""
            SELECT currency FROM daily_average_baskets
            WHERE business_date = ?
            ORDER BY currency
            """, String.class, date));

        dailyAverageBasketSnapshotService.saveSnapshot(date, List.of(
                new DailyAverageBasket(date, "EUR", 3, 12000, 4000)
        ), Instant.parse("2026-11-25T11:00:00Z"));

        assertEquals(List.of("EUR"), jdbcTemplate.queryForList("""
            SELECT currency FROM daily_average_baskets
            WHERE business_date = ?
            """, String.class, date));
        assertEquals(Long.valueOf(12000), jdbcTemplate.queryForObject("""
            SELECT items_total_cents FROM daily_average_baskets
            WHERE business_date = ? AND currency = 'EUR'
            """, Long.class, date));

        dailyAverageBasketSnapshotService.saveSnapshot(
                date, List.of(), Instant.parse("2026-11-25T12:00:00Z"));

        var empty = dailyAverageBasketSnapshotService.findByDate(date);
        assertEquals(Instant.parse("2026-11-25T12:00:00Z"), empty.refreshedAt());
        assertEquals(List.of(), empty.baskets());

        var missing = dailyAverageBasketSnapshotService.findByDate(date.minusDays(1));
        assertNull(missing.refreshedAt());
        assertEquals(List.of(), missing.baskets());

        assertEquals(Long.valueOf(0), jdbcTemplate.queryForObject("""
            SELECT COUNT(*) FROM daily_average_baskets WHERE business_date = ?
            """, Long.class, date));
        assertEquals(Long.valueOf(1), jdbcTemplate.queryForObject("""
            SELECT COUNT(*) FROM daily_average_basket_snapshots WHERE business_date = ?
            """, Long.class, date));
    }

    @Test
    void replacesSalesTotalsAndIgnoresAnOlderSnapshot() {
        LocalDate date = LocalDate.of(2026, 11, 22);
        UUID productId = new UUID(0, 1);
        UUID smallVariantId = new UUID(0, 11);
        UUID largeVariantId = new UUID(0, 12);
        Instant firstRefresh = Instant.parse("2026-11-26T09:00:00Z");
        Instant secondRefresh = Instant.parse("2026-11-26T10:00:00Z");

        var first = new DailySalesRanking(
                date,
                List.of(new ProductSales(productId, "Bouquet de roses", 5)),
                List.of(
                        new VariantSales(smallVariantId, productId,
                                "ROSE-12", "Bouquet de 12 roses", 3),
                        new VariantSales(largeVariantId, productId,
                                "ROSE-24", "Bouquet de 24 roses", 2)));

        var updated = new DailySalesRanking(
                date,
                List.of(new ProductSales(productId, "Bouquet de roses", 7)),
                List.of(new VariantSales(smallVariantId, productId,
                        "ROSE-12", "Bouquet de 12 roses", 7)));

        dailySalesSnapshotService.saveSnapshot(first, firstRefresh);
        var topOne = dailySalesSnapshotService.findTop(date, 1).orElseThrow().ranking();

        assertEquals(first.products(), topOne.products());
        assertEquals(List.of(first.variants().getFirst()), topOne.variants());
        assertEquals(List.of(3L, 2L), jdbcTemplate.queryForList("""
            SELECT quantity FROM daily_variant_sales
            WHERE business_date = ?
            ORDER BY variant_id
            """, Long.class, date));

        dailySalesSnapshotService.saveSnapshot(updated, secondRefresh);
        dailySalesSnapshotService.saveSnapshot(first, firstRefresh);

        assertEquals(List.of(7L), jdbcTemplate.queryForList("""
            SELECT quantity FROM daily_product_sales
            WHERE business_date = ? AND product_id = ?
            """, Long.class, date, productId));

        assertEquals(List.of(smallVariantId), jdbcTemplate.queryForList("""
            SELECT variant_id FROM daily_variant_sales
            WHERE business_date = ?
            """, UUID.class, date));

        assertEquals(List.of(7L), jdbcTemplate.queryForList("""
            SELECT quantity FROM daily_variant_sales
            WHERE business_date = ?
            """, Long.class, date));
        assertEquals(updated, dailySalesSnapshotService.findTop(date, 10).orElseThrow().ranking());
    }


    @Test
    void replacesStockObservationForTheSameSlotAndIgnoresAnOlderSnapshot() {
        Instant slot = Instant.parse("2026-11-27T09:00:00Z");
        Instant firstObservation = slot.plusSeconds(60);
        Instant secondObservation = slot.plusSeconds(120);
        UUID productId = new UUID(0, 1);
        UUID variantId = new UUID(0, 11);

        var available = new VariantStockObservation(
                productId, variantId, "ROSE-12", 8, VariantStockState.AVAILABLE);
        var unavailable = new VariantStockObservation(
                productId, variantId, "ROSE-12", 0, VariantStockState.UNAVAILABLE);

        stockAvailabilitySnapshotService.saveSnapshot(
                slot, firstObservation, List.of(available));
        stockAvailabilitySnapshotService.saveSnapshot(
                slot, secondObservation, List.of(unavailable));
        stockAvailabilitySnapshotService.saveSnapshot(
                slot, firstObservation, List.of(available));

        assertEquals(List.of("UNAVAILABLE"), jdbcTemplate.queryForList("""
            SELECT state FROM variant_stock_observations
            WHERE slot_start = ? AND variant_id = ?
            """, String.class, slot.atOffset(ZoneOffset.UTC), variantId));
    }

    @Test
    void readsStockHistoryInOrderAndDistinguishesAMissingSnapshot() {
        Instant from = Instant.parse("2026-11-27T12:00:00Z");
        Instant unavailableSlot = from.plusSeconds(900);
        Instant missingSlot = from.plusSeconds(1800);
        Instant availableAgainSlot = from.plusSeconds(2700);
        Instant before = from.plusSeconds(3600);

        UUID productId = new UUID(0, 2);
        UUID variantId = new UUID(0, 21);
        var available = new VariantStockObservation(
                productId, variantId, "ROSE-24", 8, VariantStockState.AVAILABLE);
        var unavailable = new VariantStockObservation(
                productId, variantId, "ROSE-24", 0, VariantStockState.UNAVAILABLE);

        stockAvailabilitySnapshotService.saveSnapshot(
                availableAgainSlot, availableAgainSlot.plusSeconds(30), List.of(available));
        stockAvailabilitySnapshotService.saveSnapshot(
                from, from.plusSeconds(30), List.of(available));
        stockAvailabilitySnapshotService.saveSnapshot(
                unavailableSlot, unavailableSlot.plusSeconds(30), List.of(unavailable));

        var history = stockAvailabilityHistoryService.findHistory(variantId, from, before);

        assertEquals(List.of(from, unavailableSlot, missingSlot, availableAgainSlot),
                history.stream().map(point -> point.slotStart()).toList());
        assertEquals(VariantStockState.AVAILABLE, history.get(0).state());
        assertEquals(VariantStockState.UNAVAILABLE, history.get(1).state());
        assertEquals(Integer.valueOf(0), history.get(1).quantity());
        assertEquals(true, history.get(1).snapshotPresent());
        assertEquals(false, history.get(2).snapshotPresent());
        assertEquals(null, history.get(2).state());
        assertEquals(VariantStockState.AVAILABLE, history.get(3).state());
    }

    @Test
    void summarizesStockAvailabilityAndDistinguishesMissingFromEmptySnapshots() {
        Instant slot = Instant.parse("2026-11-27T14:00:00Z");
        Instant observedAt = slot.plusSeconds(30);
        Instant emptySlot = slot.plusSeconds(900);
        Instant missingSlot = slot.plusSeconds(1800);
        UUID productId = new UUID(0, 3);

        stockAvailabilitySnapshotService.saveSnapshot(slot, observedAt, List.of(
                new VariantStockObservation(productId, new UUID(0, 31),
                        "ROSE-12", 8, VariantStockState.AVAILABLE),
                new VariantStockObservation(productId, new UUID(0, 32),
                        "ROSE-24", 5, VariantStockState.LOW_STOCK),
                new VariantStockObservation(productId, new UUID(0, 33),
                        "ROSE-36", 0, VariantStockState.UNAVAILABLE),
                new VariantStockObservation(productId, new UUID(0, 34),
                        "ROSE-48", null, VariantStockState.NOT_INITIALIZED)
        ));

        var summary = stockAvailabilitySnapshotService.findSummary(slot).orElseThrow();

        assertEquals(slot, summary.slotStart());
        assertEquals(observedAt, summary.observedAt());
        assertEquals(2L, summary.availableCount());
        assertEquals(1L, summary.lowStockCount());
        assertEquals(1L, summary.unavailableCount());
        assertEquals(1L, summary.notInitializedCount());
        assertEquals(new BigDecimal("33.33"), summary.unavailableRatePercent());

        stockAvailabilitySnapshotService.saveSnapshot(
                emptySlot, emptySlot.plusSeconds(30), List.of());

        var empty = stockAvailabilitySnapshotService.findSummary(emptySlot).orElseThrow();
        assertEquals(0L, empty.availableCount());
        assertNull(empty.unavailableRatePercent());
        assertTrue(stockAvailabilitySnapshotService.findSummary(missingSlot).isEmpty());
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