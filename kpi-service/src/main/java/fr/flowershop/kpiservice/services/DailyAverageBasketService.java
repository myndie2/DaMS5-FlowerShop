package fr.flowershop.kpiservice.services;

import fr.flowershop.kpiservice.clients.OrderKpiClient;
import fr.flowershop.kpiservice.dto.DailyAverageBasket;
import fr.flowershop.kpiservice.dto.PaidOrder;
import fr.flowershop.kpiservice.dto.PaidOrderPage;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class DailyAverageBasketService {

    private final OrderKpiClient orderClient;
    private final DailyAverageBasketSnapshotService snapshotService;
    private final ZoneId businessZone;

    public DailyAverageBasketService(
            OrderKpiClient orderClient,
            DailyAverageBasketSnapshotService snapshotService,
            @Value("${kpi.orders.business-zone:Europe/Paris}") String businessZone) {
        this.orderClient = orderClient;
        this.snapshotService = snapshotService;
        this.businessZone = ZoneId.of(businessZone);
    }

    public void collect(LocalDate date) {
        Instant startedAt = Instant.now();
        List<DailyAverageBasket> baskets = calculate(date);
        snapshotService.saveSnapshot(date, baskets, startedAt);
    }

    public List<DailyAverageBasket> calculate(LocalDate date) {
        Instant from = date.atStartOfDay(businessZone).toInstant();
        Instant before = date.plusDays(1).atStartOfDay(businessZone).toInstant();

        Set<UUID> seenOrders = new HashSet<>();
        Map<String, Totals> totalsByCurrency = new TreeMap<>();

        PaidOrderPage firstPage = orderClient.findPaidOrders(from, before, 0);
        addOrders(firstPage, seenOrders, totalsByCurrency);

        for (int page = 1; page < firstPage.totalPages(); page++) {
            addOrders(orderClient.findPaidOrders(from, before, page),
                    seenOrders, totalsByCurrency);
        }

        return totalsByCurrency.entrySet().stream()
                .map(entry -> entry.getValue().toBasket(date, entry.getKey()))
                .toList();
    }

    private static void addOrders(
            PaidOrderPage page,
            Set<UUID> seenOrders,
            Map<String, Totals> totalsByCurrency) {
        for (PaidOrder order : page.content()) {
            if (seenOrders.add(order.id())) {
                totalsByCurrency.merge(
                        order.currency(),
                        new Totals(1, order.itemsTotalCents()),
                        Totals::add);
            }
        }
    }

    private record Totals(long orderCount, long itemsCents) {

        Totals add(Totals other) {
            return new Totals(orderCount + other.orderCount, itemsCents + other.itemsCents);
        }

        DailyAverageBasket toBasket(LocalDate date, String currency) {
            long average = BigDecimal.valueOf(itemsCents)
                    .divide(BigDecimal.valueOf(orderCount), 0, RoundingMode.HALF_UP)
                    .longValueExact();

            return new DailyAverageBasket(date, currency, orderCount, itemsCents, average);
        }
    }
}