package fr.flowershop.productservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "attributes")
public class Attribute {

    @Id
    @Column(name = "attribute_id", nullable = false)
    private UUID attributeId;

    @Column(nullable = false, unique = true, length = 50)
    private String code;

    // Une nouvelle caractéristique est active par défaut.
    @Column(nullable = false)
    private boolean active = true;

    // Date de suppression logique ; null tant que la caractéristique n'est pas supprimée.
    @Column(name = "deleted_at")
    private Instant deletedAt;

    // Constructeur utilisé par JPA.
    protected Attribute() {
    }

    public Attribute(UUID attributeId, String code) {
        this.attributeId = attributeId;
        this.code = code;
    }

    // Permet d'instancier une caractéristique en générant automatiquement son identifiant côté application.
    public Attribute(String code) {
        this(UUID.randomUUID(), code);
    }

    public UUID getAttributeId() {
        return attributeId;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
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
}
