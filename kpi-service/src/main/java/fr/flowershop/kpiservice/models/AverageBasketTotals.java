package fr.flowershop.kpiservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public class AverageBasketTotals {

    @Column(name = "paid_order_count", nullable = false)
    private long paidOrderCount;

    @Column(name = "items_total_cents", nullable = false)
    private long itemsTotalCents;

    protected AverageBasketTotals() {
    }

    public AverageBasketTotals(long paidOrderCount, long itemsTotalCents) {
        this.paidOrderCount = paidOrderCount;
        this.itemsTotalCents = itemsTotalCents;
    }

    public long getPaidOrderCount() {
        return paidOrderCount;
    }

    public long getItemsTotalCents() {
        return itemsTotalCents;
    }
}