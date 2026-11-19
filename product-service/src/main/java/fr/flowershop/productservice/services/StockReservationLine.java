package fr.flowershop.productservice.services;

import fr.flowershop.productservice.exceptions.InvalidStockReservationRequestException;

import java.util.UUID;

public record StockReservationLine(UUID variantId, int quantity) {

    public StockReservationLine {
        if (variantId == null) {
            throw new InvalidStockReservationRequestException("variant ID is required");
        }
        if (quantity <= 0) {
            throw new InvalidStockReservationRequestException(
                    "quantity must be strictly positive for variant " + variantId
            );
        }
    }
}
