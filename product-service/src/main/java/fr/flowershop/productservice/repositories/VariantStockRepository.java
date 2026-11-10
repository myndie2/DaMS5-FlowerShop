package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.VariantStock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VariantStockRepository extends JpaRepository<VariantStock, UUID> {

    Optional<VariantStock> findByVariantId(UUID variantId);

    boolean existsByVariantId(UUID variantId);

    List<VariantStock> findAllByVariantIdIn(List<UUID> variantIds);

    @Modifying
    @Query(value = """
            UPDATE variant_stocks
            SET quantity = quantity
            WHERE variant_id = :variantId
              AND version = :expectedVersion
            """, nativeQuery = true)
    int verifyVersionForUnchangedQuantity(
            @Param("variantId") UUID variantId,
            @Param("expectedVersion") long expectedVersion
    );
}
