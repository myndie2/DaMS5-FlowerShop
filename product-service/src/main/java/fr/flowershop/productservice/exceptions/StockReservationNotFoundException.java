package fr.flowershop.productservice.exceptions;

import java.util.UUID;

public class StockReservationNotFoundException extends RuntimeException {
    public StockReservationNotFoundException(UUID orderId) {
        super("Stock reservation not found: " + orderId);
    }
}
