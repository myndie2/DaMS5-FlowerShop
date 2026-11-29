package fr.flowershop.productservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "products")
public class Product {

    @Id
    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(name = "vat_id", nullable = false)
    private UUID vatId;

    // Un produit est créé inactif.
    @Column(nullable = false)
    private boolean active = false;

    // Null tant que le produit n'est pas supprimé.
    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(nullable = false)
    private long version;

    // Constructeur utilisé par JPA.
    protected Product() {
    }

    public Product(UUID productId, UUID vatId) {
        this.productId = productId;
        this.vatId = vatId;
    }

    public UUID getProductId() {
        return productId;
    }

    public UUID getVatId() {
        return vatId;
    }

    public void setVatId(UUID vatId) {
        this.vatId = vatId;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }

    public long getVersion() {
        return version;
    }

    public void advanceVersion() {
        version = Math.incrementExact(version);
    }
}
