package fr.flowershop.orderservice.services;

import org.springframework.http.HttpStatus;

/** Messages fixes : ne jamais recopier une réponse distante, une URL ou un jeton. */
public class CheckoutException extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    public CheckoutException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() { return status; }
    public String getCode() { return code; }

    public static CheckoutException conflict(String code, String message) {
        return new CheckoutException(HttpStatus.CONFLICT, code, message);
    }

    public static CheckoutException unavailable() {
        return new CheckoutException(HttpStatus.SERVICE_UNAVAILABLE, "CHECKOUT_UNAVAILABLE",
                "La création de commande est temporairement indisponible.");
    }
}
