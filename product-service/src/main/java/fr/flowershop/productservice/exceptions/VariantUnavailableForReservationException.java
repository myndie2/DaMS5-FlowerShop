package fr.flowershop.productservice.exceptions;

import java.util.UUID;

public class VariantUnavailableForReservationException extends RuntimeException {

    public VariantUnavailableForReservationException(UUID variantId) {
        super("Variant is not commercially available for reservation: " + variantId);
    }
}
