package fr.flowershop.productservice.exceptions;

public class InvalidStockReservationRequestException extends RuntimeException {

    public InvalidStockReservationRequestException(String reason) {
        super("Invalid stock reservation request: " + reason);
    }
}
