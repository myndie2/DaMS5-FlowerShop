package fr.flowershop.kpiservice.services;

import fr.flowershop.kpiservice.clients.OrderKpiClient;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class DailyOrderCountCollector {

    private static final List<String> STATUSES = List.of(
            "PAID", "CANCELLED", "EXPIRED", "PENDING_PAYMENT", "PENDING_STOCK");

    private final OrderKpiClient orderClient;
    private final DailyOrderCountSnapshotService snapshotService;
    private final ZoneId businessZone;

    public DailyOrderCountCollector(
            OrderKpiClient orderClient,
            DailyOrderCountSnapshotService snapshotService,
            @Value("${kpi.orders.business-zone:Europe/Paris}") String businessZone) {
        this.orderClient = orderClient;
        this.snapshotService = snapshotService;
        this.businessZone = ZoneId.of(businessZone);
    }

    public void collect(LocalDate date) {
        Instant from = date.atStartOfDay(businessZone).toInstant();
        Instant before = date.plusDays(1).atStartOfDay(businessZone).toInstant();
        Instant collectionStartedAt = Instant.now();

        Map<String, Long> counts = new LinkedHashMap<>();
        for (String status : STATUSES) {
            counts.put(status, orderClient.countOrders(from, before, status));
        }

        snapshotService.saveSnapshot(date, counts, collectionStartedAt);
    }
}