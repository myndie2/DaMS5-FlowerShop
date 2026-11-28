package fr.flowershop.kpiservice.services;

import fr.flowershop.kpiservice.clients.OrderKpiClient;
import fr.flowershop.kpiservice.dto.DailySalesRanking;
import fr.flowershop.kpiservice.dto.DailySalesRanking.ProductSales;
import fr.flowershop.kpiservice.dto.DailySalesRanking.VariantSales;
import fr.flowershop.kpiservice.dto.OrderSalesDetail;
import fr.flowershop.kpiservice.dto.OrderSalesLine;
import fr.flowershop.kpiservice.dto.PaidOrder;
import fr.flowershop.kpiservice.dto.PaidOrderPage;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class DailySalesRankingService {

    private final OrderKpiClient orderClient;
    private final ZoneId businessZone;
    private final DailySalesSnapshotService snapshotService;

    public DailySalesRankingService(
            OrderKpiClient orderClient,
            DailySalesSnapshotService snapshotService,
            @Value("${kpi.orders.business-zone:Europe/Paris}") String businessZone) {
        this.orderClient = orderClient;
        this.snapshotService = snapshotService;
        this.businessZone = ZoneId.of(businessZone);
    }

    private DailySalesRanking calculateAll(LocalDate date) {

        Instant from = date.atStartOfDay(businessZone).toInstant();
        Instant before = date.plusDays(1).atStartOfDay(businessZone).toInstant();

        Set<UUID> seenOrders = new HashSet<>();
        Map<UUID, ProductSales> products = new HashMap<>();
        Map<UUID, VariantSales> variants = new HashMap<>();

        PaidOrderPage page = orderClient.findPaidOrders(from, before, 0);
        int totalPages = page.totalPages();
        addPage(page, seenOrders, products, variants);

        for (int pageNumber = 1; pageNumber < totalPages; pageNumber++) {
            addPage(orderClient.findPaidOrders(from, before, pageNumber),
                    seenOrders, products, variants);
        }

        return new DailySalesRanking(
                date,
                products.values().stream()
                        .sorted(Comparator.comparingLong(ProductSales::quantity).reversed()
                                .thenComparing(ProductSales::productId))
                        .toList(),
                variants.values().stream()
                        .sorted(Comparator.comparingLong(VariantSales::quantity).reversed()
                                .thenComparing(VariantSales::variantId))
                        .toList());
    }

    private void addPage(
            PaidOrderPage page,
            Set<UUID> seenOrders,
            Map<UUID, ProductSales> products,
            Map<UUID, VariantSales> variants) {
        for (PaidOrder order : page.content()) {
            if (!seenOrders.add(order.id())) {
                continue;
            }

            OrderSalesDetail detail = orderClient.findOrderSalesDetail(order.id());
            if (!"PAID".equals(detail.status())) {
                continue;
            }

            for (OrderSalesLine line : detail.items()) {
                products.merge(
                        line.productId(),
                        new ProductSales(line.productId(), line.label(), line.quantity()),
                        (current, next) -> new ProductSales(
                                current.productId(), current.label(),
                                current.quantity() + next.quantity()));

                variants.merge(
                        line.variantId(),
                        new VariantSales(line.variantId(), line.productId(),
                                line.sku(), line.label(), line.quantity()),
                        (current, next) -> new VariantSales(
                                current.variantId(), current.productId(),
                                current.sku(), current.label(),
                                current.quantity() + next.quantity()));
            }
        }
    }

    public void collect(LocalDate date) {
        Instant startedAt = Instant.now();
        DailySalesRanking ranking = calculateAll(date);
        snapshotService.saveSnapshot(ranking, startedAt);
    }

    public DailySalesRanking calculate(LocalDate date, int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("La taille du classement doit être positive.");
        }

        DailySalesRanking ranking = calculateAll(date);
        return new DailySalesRanking(
                ranking.businessDate(),
                ranking.products().stream().limit(limit).toList(),
                ranking.variants().stream().limit(limit).toList());
    }
}