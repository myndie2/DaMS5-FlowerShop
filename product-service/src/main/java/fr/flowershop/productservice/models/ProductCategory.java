package fr.flowershop.productservice.models;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "product_categories")
public class ProductCategory {

    @EmbeddedId
    private ProductCategoryId id;

    // Constructeur utilisé par JPA.
    protected ProductCategory() {
    }

    public ProductCategory(ProductCategoryId id) {
        this.id = id;
    }

    public ProductCategoryId getId() {
        return id;
    }
}