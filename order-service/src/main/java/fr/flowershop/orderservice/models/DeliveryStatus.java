package fr.flowershop.orderservice.models;

public enum DeliveryStatus {
    TO_PREPARE, PREPARING, SHIPPED, DELIVERED, READY_FOR_PICKUP, PICKED_UP, FAILED, RETURNED;

    public boolean canTransitionTo(DeliveryStatus next) {
        if (next == null) {
            return false;
        }
        if (this == next) {
            return true;
        }
        return switch (this) {
            case TO_PREPARE -> next == PREPARING;
            case PREPARING -> next == SHIPPED || next == READY_FOR_PICKUP;
            case SHIPPED -> next == DELIVERED || next == FAILED || next == RETURNED;
            case FAILED -> next == SHIPPED || next == RETURNED;
            case DELIVERED, PICKED_UP -> next == RETURNED;
            case READY_FOR_PICKUP -> next == PICKED_UP || next == RETURNED;
            case RETURNED -> false;
        };
    }
}
