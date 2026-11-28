package fr.flowershop.kpiservice.services;

import java.time.Instant;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import fr.flowershop.kpiservice.observability.KpiCollectionMetrics;
import fr.flowershop.kpiservice.observability.KpiCollectionMetrics.Family;

@Component
@ConditionalOnProperty(name = "kpi.stock.collection.enabled", havingValue = "true")
public class StockAvailabilityScheduler {

    private static final Logger LOGGER = LoggerFactory.getLogger(StockAvailabilityScheduler.class);

    private final StockAvailabilityCollector collector;
    private final StockAvailabilitySnapshotService snapshotService;
    private final long slotDurationSeconds;
    private final KpiCollectionMetrics metrics;

    public StockAvailabilityScheduler(
            StockAvailabilityCollector collector,
            StockAvailabilitySnapshotService snapshotService,
            KpiCollectionMetrics metrics,
            @Value("${kpi.stock.collection.interval-minutes}") int intervalMinutes) {
        if (intervalMinutes < 1) {
            throw new IllegalArgumentException("L’intervalle de collecte doit être positif.");
        }

        this.collector = collector;
        this.snapshotService = snapshotService;
        this.metrics = metrics;
        this.slotDurationSeconds = TimeUnit.MINUTES.toSeconds(intervalMinutes);
    }

    @Scheduled(
            fixedRateString = "${kpi.stock.collection.interval-minutes}",
            timeUnit = TimeUnit.MINUTES)
    public void collectCurrentSlot() {
        Instant observedAt = Instant.now();
        long slotStartSeconds = Math.floorDiv(
                observedAt.getEpochSecond(), slotDurationSeconds) * slotDurationSeconds;
        Instant slotStart = Instant.ofEpochSecond(slotStartSeconds);

        try {
            metrics.record(Family.STOCKS, () -> {
                var observations = collector.collect();
                snapshotService.saveSnapshot(slotStart, observedAt, observations);
            });
        } catch (RuntimeException exception) {
            LOGGER.warn("Échec de collecte KPI : famille={}, créneau={}, source=ProductService, type={}", Family.STOCKS, slotStart, exception.getClass().getSimpleName());
        }
    }
}