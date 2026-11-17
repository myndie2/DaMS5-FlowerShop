package fr.flowershop.orderservice.models;

public enum PaymentStatus {
    CREATED, REQUIRES_ACTION, PROCESSING, SUCCEEDED, FAILED, CANCELLED;

    public boolean canTransitionTo(PaymentStatus next) {
        if (next == null) {
            return false;
        }
        if (this == next) {
            return true;
        }
        // Un refus est réessayable ; un succès et une annulation sont terminaux.
        return this != SUCCEEDED && this != CANCELLED && next != CREATED;
    }
}
