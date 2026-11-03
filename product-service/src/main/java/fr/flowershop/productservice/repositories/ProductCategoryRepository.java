package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.ProductCategory;
import fr.flowershop.productservice.models.ProductCategoryId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ProductCategoryRepository
        extends JpaRepository<ProductCategory, ProductCategoryId> {

    List<ProductCategory> findAllByIdProductId(UUID productId);

    List<ProductCategory> findAllByIdProductIdIn(List<UUID> productIds);

    void deleteAllByIdProductId(UUID productId);

    // Détache la catégorie uniquement des produits non supprimés.
    @Modifying(flushAutomatically = true)
    @Query("""
            DELETE FROM ProductCategory association
            WHERE association.id.categoryId = :categoryId
              AND association.id.productId IN (
                  SELECT product.productId
                  FROM Product product
                  WHERE product.deletedAt IS NULL
              )
            """)
    int deleteCategoryLinksForNonDeletedProducts(
            @Param("categoryId") UUID categoryId
    );
}