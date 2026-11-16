package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.Variant;
import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    // Verrouille la variante jusqu'à la fin de la transaction pour éviter des modifications concurrentes de ses images.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT variant FROM Variant variant
            WHERE variant.variantId = :variantId
              AND variant.deletedAt IS NULL
            """)
    Optional<Variant> findByIdForImageUpdate(
            @Param("variantId") UUID variantId
    );
}
