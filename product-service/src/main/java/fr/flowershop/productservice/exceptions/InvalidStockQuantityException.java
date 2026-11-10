package fr.flowershop.productservice.exceptions;

public class InvalidStockQuantityException extends RuntimeException {

    public InvalidStockQuantityException(int quantity) {
        super("Stock quantity must be greater than or equal to zero: " + quantity);
    }
}
