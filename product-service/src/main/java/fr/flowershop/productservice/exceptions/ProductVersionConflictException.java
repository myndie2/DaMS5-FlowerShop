package fr.flowershop.productservice.exceptions;

import java.util.UUID;

public class ProductVersionConflictException extends RuntimeException {
    public ProductVersionConflictException(UUID productId) {
        super("Product changed since it was loaded: " + productId);
    }
}
