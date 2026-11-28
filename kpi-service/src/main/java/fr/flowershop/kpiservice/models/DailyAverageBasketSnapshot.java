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
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

@Entity
@Table(name = "daily_average_basket_snapshots")
public class DailyAverageBasketSnapshot {

    @Id
    @Column(name = "business_date")
    private LocalDate businessDate;

    @Column(name = "refreshed_at", nullable = false)
    private Instant refreshedAt;

    @ElementCollection
    @CollectionTable(
            name = "daily_average_baskets",
            joinColumns = @JoinColumn(name = "business_date"))
    @MapKeyColumn(name = "currency", length = 3, nullable = false)
    private Map<String, AverageBasketTotals> totalsByCurrency = new HashMap<>();

    protected DailyAverageBasketSnapshot() {
    }

    public void replaceTotals(Map<String, AverageBasketTotals> totals) {
        totalsByCurrency.clear();
        totalsByCurrency.putAll(totals);
    }

    public Instant getRefreshedAt() {
        return refreshedAt;
    }

    public Map<String, AverageBasketTotals> getTotalsByCurrency() {
        return Map.copyOf(totalsByCurrency);
    }
}