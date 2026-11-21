package fr.flowershop.orderservice.ports;

/** Refus métier explicite de ProductService, sans données de requête sensibles. */
public class StockReservationRejected extends RuntimeException {
    private final String code;

    public StockReservationRejected(String code) {
        super("Réconciliation de stock refusée.");
        this.code = code != null && code.matches("[A-Z0-9_]{1,40}") ? code : "STOCK_REJECTED";
    }

    public String code() { return code; }
}
