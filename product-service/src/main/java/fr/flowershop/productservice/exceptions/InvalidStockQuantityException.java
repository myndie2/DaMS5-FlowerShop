package fr.flowershop.productservice.exceptions;

public class InvalidStockQuantityException extends RuntimeException {

    private final String code;

    public InvalidStockQuantityException(int quantity) {
        super("Stock quantity must be greater than or equal to zero: " + quantity);
        this.code = "VALIDATION_FAILED";
    }

    public InvalidStockQuantityException(int quantity, long reserved) {
        super("Stock quantity leaves insufficient room for reserved units: " + quantity + " + " + reserved);
        this.code = "STOCK_RESERVATION_CAPACITY";
    }

    public String getCode() {
        return code;
    }
}
