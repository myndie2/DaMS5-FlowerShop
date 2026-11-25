package fr.flowershop.kpiservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "daily_order_counts")
public class DailyOrderCount {

    @EmbeddedId
    private DailyOrderCountId id;

    @Column(name = "order_count", nullable = false)
    private long count;

    @Column(name = "refreshed_at", nullable = false)
    private Instant refreshedAt;

    protected DailyOrderCount() {
    }

    public DailyOrderCount(
            LocalDate businessDate, String status, long count, Instant refreshedAt) {
        this.id = new DailyOrderCountId(businessDate, status);
        this.count = count;
        this.refreshedAt = refreshedAt;
    }

    public LocalDate getBusinessDate() {
        return id.getBusinessDate();
    }

    public String getStatus() {
        return id.getStatus();
    }

    public long getCount() {
        return count;
    }

    public Instant getRefreshedAt() {
        return refreshedAt;
    }
}