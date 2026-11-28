package fr.flowershop.kpiservice.services;

import java.time.Instant;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "kpi.stock.collection.enabled", havingValue = "true")
public class StockAvailabilityScheduler {

    private static final Logger LOGGER = LoggerFactory.getLogger(StockAvailabilityScheduler.class);

    private final StockAvailabilityCollector collector;
    private final StockAvailabilitySnapshotService snapshotService;
    private final long slotDurationSeconds;

    public StockAvailabilityScheduler(
            StockAvailabilityCollector collector,
            StockAvailabilitySnapshotService snapshotService,
            @Value("${kpi.stock.collection.interval-minutes}") int intervalMinutes) {
        if (intervalMinutes < 1) {
            throw new IllegalArgumentException("L’intervalle de collecte doit être positif.");
        }

        this.collector = collector;
        this.snapshotService = snapshotService;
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
            var observations = collector.collect();
            snapshotService.saveSnapshot(slotStart, observedAt, observations);
        } catch (RuntimeException exception) {
            LOGGER.warn("Échec de la collecte des stocks pour le créneau {}", slotStart, exception);
        }
    }
}