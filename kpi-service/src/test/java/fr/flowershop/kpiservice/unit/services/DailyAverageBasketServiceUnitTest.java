package fr.flowershop.kpiservice.unit.services;

import fr.flowershop.kpiservice.clients.OrderKpiClient;
import fr.flowershop.kpiservice.dto.DailyAverageBasket;
import fr.flowershop.kpiservice.dto.PaidOrder;
import fr.flowershop.kpiservice.dto.PaidOrderPage;
import fr.flowershop.kpiservice.services.DailyAverageBasketService;
import fr.flowershop.kpiservice.services.DailyAverageBasketSnapshotService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DailyAverageBasketServiceUnitTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 24);
    private static final Instant FROM = Instant.parse("2026-11-23T23:00:00Z");
    private static final Instant BEFORE = Instant.parse("2026-11-24T23:00:00Z");

    private final OrderKpiClient client = mock(OrderKpiClient.class);
    private final DailyAverageBasketSnapshotService snapshotService =
            mock(DailyAverageBasketSnapshotService.class);
    private final DailyAverageBasketService service =
            new DailyAverageBasketService(client, snapshotService, "Europe/Paris");

    @Test
    void calculatesOneAveragePerCurrencyAcrossPagesWithoutDuplicates() {
        PaidOrder first = paidOrder("EUR", 3000);
        PaidOrder second = paidOrder("EUR", 5000);
        PaidOrder third = paidOrder("USD", 2500);

        when(client.findPaidOrders(FROM, BEFORE, 0))
                .thenReturn(new PaidOrderPage(List.of(first), 2));
        when(client.findPaidOrders(FROM, BEFORE, 1))
                .thenReturn(new PaidOrderPage(List.of(first, second, third), 2));

        assertEquals(List.of(
                new DailyAverageBasket(DAY, "EUR", 2, 8000, 4000),
                new DailyAverageBasket(DAY, "USD", 1, 2500, 2500)
        ), service.calculate(DAY));
    }

    @Test
    void savesAnEmptySnapshotWhenThereAreNoPaidOrders() {
        when(client.findPaidOrders(FROM, BEFORE, 0))
                .thenReturn(new PaidOrderPage(List.of(), 0));

        service.collect(DAY);

        verify(snapshotService).saveSnapshot(
                eq(DAY), eq(List.<DailyAverageBasket>of()), any(Instant.class));
    }

    @Test
    void doesNotSaveAPartialSnapshotWhenTheSecondPageFails() {
        when(client.findPaidOrders(FROM, BEFORE, 0))
                .thenReturn(new PaidOrderPage(List.of(paidOrder("EUR", 3000)), 2));
        when(client.findPaidOrders(FROM, BEFORE, 1))
                .thenThrow(new IllegalStateException("OrderService indisponible"));

        assertThrows(IllegalStateException.class, () -> service.collect(DAY));
        verifyNoInteractions(snapshotService);
    }

    private static PaidOrder paidOrder(String currency, long itemsTotalCents) {
        return new PaidOrder(UUID.randomUUID(), FROM, currency, itemsTotalCents);
    }
}