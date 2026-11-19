package fr.flowershop.productservice.exceptions;

import java.util.UUID;

public class StockReservationRequestConflictException extends RuntimeException {

    public StockReservationRequestConflictException(UUID orderId) {
        super("Reservation request conflicts with existing reservation for order: " + orderId);
    }
}
