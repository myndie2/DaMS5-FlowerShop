package fr.flowershop.kpiservice.unit.services;

import fr.flowershop.kpiservice.clients.OrderKpiClient;
import fr.flowershop.kpiservice.dto.DailySalesRanking.ProductSales;
import fr.flowershop.kpiservice.dto.DailySalesRanking.VariantSales;
import fr.flowershop.kpiservice.dto.OrderSalesDetail;
import fr.flowershop.kpiservice.dto.OrderSalesLine;
import fr.flowershop.kpiservice.dto.PaidOrder;
import fr.flowershop.kpiservice.dto.PaidOrderPage;
import fr.flowershop.kpiservice.services.DailySalesRankingService;
import fr.flowershop.kpiservice.services.DailySalesSnapshotService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DailySalesRankingServiceUnitTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 24);
    private static final Instant FROM = Instant.parse("2026-11-23T23:00:00Z");
    private static final Instant BEFORE = Instant.parse("2026-11-24T23:00:00Z");

    private final OrderKpiClient client = mock(OrderKpiClient.class);
    private final DailySalesRankingService service =
            new DailySalesRankingService(
                    client, mock(DailySalesSnapshotService.class), "Europe/Paris");

    @Test
    void aggregatesProductsAndVariantsAcrossPagesWithoutCountingAnOrderTwice() {
        UUID productId = new UUID(0, 1);
        UUID smallVariantId = new UUID(0, 11);
        UUID largeVariantId = new UUID(0, 12);

        PaidOrder first = order(101);
        PaidOrder second = order(102);
        PaidOrder cancelled = order(103);

        when(client.findPaidOrders(FROM, BEFORE, 0))
                .thenReturn(new PaidOrderPage(List.of(first), 2));
        when(client.findPaidOrders(FROM, BEFORE, 1))
                .thenReturn(new PaidOrderPage(List.of(first, second, cancelled), 2));

        when(client.findOrderSalesDetail(first.id())).thenReturn(
                new OrderSalesDetail("PAID", List.of(
                        new OrderSalesLine(productId, smallVariantId,
                                "ROSE-12", "Bouquet de 12 roses", 3))));
        when(client.findOrderSalesDetail(second.id())).thenReturn(
                new OrderSalesDetail("PAID", List.of(
                        new OrderSalesLine(productId, largeVariantId,
                                "ROSE-24", "Bouquet de 24 roses", 2))));
        when(client.findOrderSalesDetail(cancelled.id())).thenReturn(
                new OrderSalesDetail("CANCELLED", List.of(
                        new OrderSalesLine(productId, smallVariantId,
                                "ROSE-12", "Bouquet de 12 roses", 10))));

        var ranking = service.calculate(DAY, 10);

        assertEquals(DAY, ranking.businessDate());
        assertEquals(List.of(
                new ProductSales(productId, "Bouquet de 12 roses", 5)
        ), ranking.products());
        assertEquals(List.of(
                new VariantSales(smallVariantId, productId,
                        "ROSE-12", "Bouquet de 12 roses", 3),
                new VariantSales(largeVariantId, productId,
                        "ROSE-24", "Bouquet de 24 roses", 2)
        ), ranking.variants());
        verify(client).findOrderSalesDetail(first.id());
    }

    @Test
    void breaksTiesByIdentifierBeforeApplyingTheLimit() {
        UUID firstProductId = new UUID(0, 1);
        UUID secondProductId = new UUID(0, 2);
        UUID firstVariantId = new UUID(0, 11);
        UUID secondVariantId = new UUID(0, 12);
        PaidOrder order = order(101);

        when(client.findPaidOrders(FROM, BEFORE, 0))
                .thenReturn(new PaidOrderPage(List.of(order), 1));
        when(client.findOrderSalesDetail(order.id())).thenReturn(
                new OrderSalesDetail("PAID", List.of(
                        new OrderSalesLine(secondProductId, secondVariantId,
                                "TULIPE", "Bouquet de tulipes", 3),
                        new OrderSalesLine(firstProductId, firstVariantId,
                                "ROSE", "Bouquet de roses", 3))));

        var ranking = service.calculate(DAY, 1);

        assertEquals(List.of(
                new ProductSales(firstProductId, "Bouquet de roses", 3)
        ), ranking.products());
        assertEquals(List.of(
                new VariantSales(firstVariantId, firstProductId,
                        "ROSE", "Bouquet de roses", 3)
        ), ranking.variants());
    }

    private static PaidOrder order(long id) {
        return new PaidOrder(new UUID(0, id), FROM, "EUR", 3000);
    }
}