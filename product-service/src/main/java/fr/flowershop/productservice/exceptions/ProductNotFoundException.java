package fr.flowershop.productservice.exceptions;

import java.util.UUID;

public class ProductNotFoundException extends RuntimeException {

    public ProductNotFoundException(UUID productId) {
        super("Product does not exist or is deleted: " + productId);
    }
}
