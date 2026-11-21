package fr.flowershop.productservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "stock_reservation_items")
public class StockReservationItem {

    @EmbeddedId
    private StockReservationItemId id;

    @Column(nullable = false)
    private int quantity;

    // Constructeur utilisé par JPA.
    protected StockReservationItem() {
    }

    public StockReservationItem(StockReservationItemId id, int quantity) {
        this.id = id;
        this.quantity = quantity;
    }

    public StockReservationItem(UUID orderId, UUID variantId, int quantity) {
        this(new StockReservationItemId(orderId, variantId), quantity);
    }

    public StockReservationItemId getId() {
        return id;
    }

    public int getQuantity() {
        return quantity;
    }
}
