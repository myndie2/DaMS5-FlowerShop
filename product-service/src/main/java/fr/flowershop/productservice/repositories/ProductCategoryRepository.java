package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.ProductCategory;
import fr.flowershop.productservice.models.ProductCategoryId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ProductCategoryRepository
        extends JpaRepository<ProductCategory, ProductCategoryId> {

    List<ProductCategory> findAllByIdProductId(UUID productId);

    List<ProductCategory> findAllByIdProductIdIn(List<UUID> productIds);

    void deleteAllByIdProductId(UUID productId);
}