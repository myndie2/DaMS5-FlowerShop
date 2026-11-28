package fr.flowershop.kpiservice.services;

import fr.flowershop.kpiservice.dto.VariantStockHistoryPoint;
import fr.flowershop.kpiservice.models.VariantStockState;
import fr.flowershop.kpiservice.repositories.StockAvailabilitySnapshotRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class StockAvailabilityHistoryService {

    private final StockAvailabilitySnapshotRepository repository;
    private final long slotSeconds;

    public StockAvailabilityHistoryService(
            StockAvailabilitySnapshotRepository repository,
            @Value("${kpi.stock.collection.interval-minutes:15}") int intervalMinutes) {
        if (intervalMinutes < 1) {
            throw new IllegalArgumentException("L’intervalle de collecte doit être positif.");
        }
        this.repository = repository;
        this.slotSeconds = Duration.ofMinutes(intervalMinutes).toSeconds();
    }

    public List<VariantStockHistoryPoint> findHistory(
            UUID variantId, Instant from, Instant before) {
        if (!from.isBefore(before) || !isSlotBoundary(from) || !isSlotBoundary(before)) {
            throw new IllegalArgumentException(
                    "La plage doit être croissante et alignée sur les créneaux de collecte.");
        }

        Map<Instant, VariantStockHistoryPoint> observed = new HashMap<>();
        for (var row : repository.findVariantHistory(
                variantId, from.atOffset(ZoneOffset.UTC), before.atOffset(ZoneOffset.UTC))) {
            Instant slotStart = row.getSlotStart();
            VariantStockState state = row.getState() == null
                    ? null : VariantStockState.valueOf(row.getState());

            observed.put(slotStart, new VariantStockHistoryPoint(
                    slotStart, true, row.getObservedAt(), state, row.getQuantity()));
        }

        var history = new ArrayList<VariantStockHistoryPoint>();
        for (Instant slot = from; slot.isBefore(before); slot = slot.plusSeconds(slotSeconds)) {
            var observation = observed.get(slot);
            history.add(observation != null
                    ? observation
                    : new VariantStockHistoryPoint(slot, false, null, null, null));
        }
        return List.copyOf(history);
    }

    private boolean isSlotBoundary(Instant instant) {
        return instant.getNano() == 0 && Math.floorMod(instant.getEpochSecond(), slotSeconds) == 0;
    }
}