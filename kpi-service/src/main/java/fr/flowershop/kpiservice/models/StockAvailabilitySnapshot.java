package fr.flowershop.kpiservice.models;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "stock_availability_snapshots")
public class StockAvailabilitySnapshot {

    @Id
    @Column(name = "slot_start")
    private Instant slotStart;

    @Column(name = "observed_at", nullable = false)
    private Instant observedAt;

    @ElementCollection
    @CollectionTable(
            name = "variant_stock_observations",
            joinColumns = @JoinColumn(name = "slot_start"))
    @MapKeyColumn(name = "variant_id", nullable = false)
    private Map<UUID, VariantStockObservationValue> observations = new HashMap<>();

    protected StockAvailabilitySnapshot() {
    }

    public void replaceObservations(Map<UUID, VariantStockObservationValue> observations) {
        this.observations.clear();
        this.observations.putAll(observations);
    }

    public Instant getObservedAt() {
        return observedAt;
    }

    public Map<UUID, VariantStockObservationValue> getObservations() {
        return Map.copyOf(observations);
    }
}