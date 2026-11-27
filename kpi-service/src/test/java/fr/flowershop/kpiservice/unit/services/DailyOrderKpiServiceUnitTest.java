package fr.flowershop.kpiservice.unit.services;

import fr.flowershop.kpiservice.models.DailyOrderCount;
import fr.flowershop.kpiservice.repositories.DailyOrderCountRepository;
import fr.flowershop.kpiservice.services.DailyOrderKpiService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DailyOrderKpiServiceUnitTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 23);
    private static final Instant REFRESHED_AT = Instant.parse("2026-11-25T10:00:00Z");

    private final DailyOrderCountRepository repository = mock(DailyOrderCountRepository.class);
    private final DailyOrderKpiService service = new DailyOrderKpiService(repository);

    @Test
    void calculatesTotalAndRatesFromTheSnapshot() {
        when(repository.findById_BusinessDateBetweenOrderById_BusinessDateAscId_StatusAsc(DAY, DAY))
                .thenReturn(snapshot(12, 3, 5));

        var kpi = service.findByDateRange(DAY, DAY).getFirst();

        assertEquals(Long.valueOf(20), kpi.totalOrders());
        assertEquals(new BigDecimal("60.00"), kpi.paymentRatePercent());
        assertEquals(new BigDecimal("15.00"), kpi.expirationRatePercent());
        assertEquals(REFRESHED_AT, kpi.refreshedAt());
    }

    @Test
    void distinguishesACollectedZeroFromAMissingSnapshot() {
        LocalDate nextDay = DAY.plusDays(1);
        when(repository.findById_BusinessDateBetweenOrderById_BusinessDateAscId_StatusAsc(DAY, nextDay))
                .thenReturn(snapshot(0, 0, 0));

        var results = service.findByDateRange(DAY, nextDay);
        var collected = results.getFirst();
        var missing = results.getLast();

        assertEquals(2, results.size());
        assertEquals(DAY, collected.businessDate());
        assertEquals(Long.valueOf(0), collected.totalOrders());
        assertEquals(REFRESHED_AT, collected.refreshedAt());
        assertNull(collected.paymentRatePercent());
        assertNull(collected.expirationRatePercent());

        assertEquals(nextDay, missing.businessDate());
        assertNull(missing.totalOrders());
        assertNull(missing.refreshedAt());
    }

    private static List<DailyOrderCount> snapshot(long paid, long expired, long pendingPayment) {
        return List.of(
                new DailyOrderCount(DAY, "PAID", paid, REFRESHED_AT),
                new DailyOrderCount(DAY, "EXPIRED", expired, REFRESHED_AT),
                new DailyOrderCount(DAY, "PENDING_PAYMENT", pendingPayment, REFRESHED_AT),
                new DailyOrderCount(DAY, "PENDING_STOCK", 0, REFRESHED_AT),
                new DailyOrderCount(DAY, "CANCELLED", 0, REFRESHED_AT)
        );
    }
}