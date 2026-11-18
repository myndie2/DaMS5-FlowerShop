package fr.flowershop.orderservice.models;

/** Livraison et remboursement possèdent leurs propres états, sans effacer le paiement. */
public enum OrderStatus {
    PENDING_STOCK, PENDING_PAYMENT, PAID, CANCELLED, EXPIRED
}
