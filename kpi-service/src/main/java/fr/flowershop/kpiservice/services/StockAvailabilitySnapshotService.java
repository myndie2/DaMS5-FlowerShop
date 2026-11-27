package fr.flowershop.kpiservice.services;

import fr.flowershop.kpiservice.dto.VariantStockObservation;
import fr.flowershop.kpiservice.models.VariantStockObservationValue;
import fr.flowershop.kpiservice.repositories.StockAvailabilitySnapshotRepository;
import fr.flowershop.kpiservice.dto.StockAvailabilitySummary;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StockAvailabilitySnapshotService {

    private final StockAvailabilitySnapshotRepository repository;

    public StockAvailabilitySnapshotService(StockAvailabilitySnapshotRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public void saveSnapshot(
            Instant slotStart, Instant observedAt, List<VariantStockObservation> observations) {
        int updated = repository.upsertSnapshot(
                slotStart.atOffset(ZoneOffset.UTC),
                observedAt.atOffset(ZoneOffset.UTC));

        if (updated == 0) {
            return;
        }

        Map<UUID, VariantStockObservationValue> values = new HashMap<>();
        for (VariantStockObservation observation : observations) {
            values.put(observation.variantId(), new VariantStockObservationValue(
                    observation.productId(),
                    observation.sku(),
                    observation.quantity(),
                    observation.state()));
        }

        repository.findById(slotStart).orElseThrow().replaceObservations(values);
    }

    @Transactional(readOnly = true)
    public Optional<StockAvailabilitySummary> findSummary(Instant slotStart) {
        return repository.findById(slotStart).map(snapshot -> {
            long available = 0;
            long lowStock = 0;
            long unavailable = 0;
            long notInitialized = 0;

            for (var observation : snapshot.getObservations().values()) {
                switch (observation.getState()) {
                    case AVAILABLE -> available++;
                    case LOW_STOCK -> {
                        available++;
                        lowStock++;
                    }
                    case UNAVAILABLE -> unavailable++;
                    case NOT_INITIALIZED -> notInitialized++;
                }
            }

            long initialized = available + unavailable;
            BigDecimal unavailableRate = initialized == 0 ? null
                    : BigDecimal.valueOf(unavailable)
                    .movePointRight(2)
                    .divide(BigDecimal.valueOf(initialized), 2, RoundingMode.HALF_UP);

            return new StockAvailabilitySummary(
                    slotStart, snapshot.getObservedAt(), available, lowStock,
                    unavailable, notInitialized, unavailableRate);
        });
    }
}