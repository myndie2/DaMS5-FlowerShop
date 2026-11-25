package fr.flowershop.kpiservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.time.LocalDate;
import java.util.Objects;

@Embeddable
public class DailyOrderCountId implements Serializable {

    private static final long serialVersionUID = 1L;

    @Column(name = "business_date", nullable = false)
    private LocalDate businessDate;

    @Column(name = "order_status", nullable = false, length = 32)
    private String status;

    protected DailyOrderCountId() {
    }

    public DailyOrderCountId(LocalDate businessDate, String status) {
        this.businessDate = businessDate;
        this.status = status;
    }

    public LocalDate getBusinessDate() {
        return businessDate;
    }

    public String getStatus() {
        return status;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof DailyOrderCountId that)) {
            return false;
        }
        return Objects.equals(businessDate, that.businessDate)
                && Objects.equals(status, that.status);
    }

    @Override
    public int hashCode() {
        return Objects.hash(businessDate, status);
    }
}