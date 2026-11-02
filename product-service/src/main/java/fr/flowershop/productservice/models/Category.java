package fr.flowershop.productservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;
import java.time.Instant;

@Entity
@Table(name = "categories")
public class Category {

    @Id
    @Column(name = "category_id", nullable = false)
    private UUID categoryId;

    // Une nouvelle catégorie est active par défaut.
    @Column(nullable = false)
    private boolean active = true;

    // Date de suppression logique ; null tant que la catégorie n'est pas supprimée.
    @Column(name = "deleted_at")
    private Instant deletedAt;

    // Constructeur utilisé par JPA.
    protected Category() {
    }

    public Category(UUID categoryId) {
        this.categoryId = categoryId;
    }

    public UUID getCategoryId() {
        return categoryId;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public Instant getDeletedAt() { return deletedAt; }

    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }
}