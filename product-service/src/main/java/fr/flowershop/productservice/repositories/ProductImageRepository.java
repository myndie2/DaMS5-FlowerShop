package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.ProductImage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductImageRepository
        extends JpaRepository<ProductImage, UUID> {

    List<ProductImage> findByVariantIdOrderByPositionAsc(UUID variantId);

    Optional<ProductImage> findByImageIdAndVariantId(
            UUID imageId,
            UUID variantId
    );

    boolean existsByStorageKey(String storageKey);
}