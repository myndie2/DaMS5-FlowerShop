package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.Variant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VariantRepository extends JpaRepository<Variant, UUID> {

    Optional<Variant> findByVariantIdAndDeletedAtIsNull(UUID variantId);

    List<Variant> findAllByProductIdAndDeletedAtIsNullOrderBySkuAsc(UUID productId);

    List<Variant> findAllByProductIdAndActiveTrueAndDeletedAtIsNullOrderBySkuAsc(UUID productId);

    boolean existsBySku(String sku);

    boolean existsBySkuAndVariantIdNot(String sku, UUID variantId);

    boolean existsByProductIdAndActiveTrueAndDeletedAtIsNull(UUID productId);

    List<Variant> findAllByProductIdInAndDeletedAtIsNull(List<UUID> productIds);

    List<Variant> findAllByProductIdInAndActiveTrueAndDeletedAtIsNull(List<UUID> productIds);
}
