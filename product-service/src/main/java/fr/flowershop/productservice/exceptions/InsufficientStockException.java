package fr.flowershop.productservice.exceptions;

import java.util.UUID;

public class InsufficientStockException extends RuntimeException {

    public InsufficientStockException(
            UUID variantId,
            int requestedQuantity,
            int availableQuantity
    ) {
        super("Insufficient stock for variant " + variantId
                + ": requested " + requestedQuantity
                + ", available " + availableQuantity);
    }
}
