package fr.flowershop.productservice.services;

import fr.flowershop.productservice.exceptions.InvalidStockReservationRequestException;

import java.util.List;
import java.util.UUID;

public record StockReservationCommand(UUID orderId, List<StockReservationLine> lines) {

    public StockReservationCommand {
        if (orderId == null) {
            throw new InvalidStockReservationRequestException("order ID is required");
        }
        if (lines == null || lines.isEmpty()) {
            throw new InvalidStockReservationRequestException(
                    "at least one reservation line is required"
            );
        }
        if (lines.stream().anyMatch(line -> line == null)) {
            throw new InvalidStockReservationRequestException(
                    "reservation lines must not contain null values"
            );
        }

        lines = List.copyOf(lines);
    }
}
