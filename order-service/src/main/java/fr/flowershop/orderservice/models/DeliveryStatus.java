package fr.flowershop.orderservice.models;

public enum DeliveryStatus {
    PREPARING, SHIPPED, DELIVERED, FAILED, RETURNED;

    public boolean canTransitionTo(DeliveryStatus next) {
        if (next == null) {
            return false;
        }
        if (this == next) {
            return true;
        }
        return switch (this) {
            case PREPARING -> next == SHIPPED;
            case SHIPPED -> next == DELIVERED || next == FAILED || next == RETURNED;
            case FAILED -> next == SHIPPED || next == RETURNED;
            case DELIVERED -> next == RETURNED;
            case RETURNED -> false;
        };
    }
}
