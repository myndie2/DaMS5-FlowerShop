package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.VariantPrice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VariantPriceRepository extends JpaRepository<VariantPrice, UUID> {

    Optional<VariantPrice> findByVariantId(UUID variantId);

    boolean existsByVariantId(UUID variantId);

    List<VariantPrice> findAllByVariantIdIn(List<UUID> variantIds);

    @Modifying
    @Query(value = """
            UPDATE variant_prices
            SET amount_ht = amount_ht
            WHERE variant_id = :variantId
              AND version = :expectedVersion
            """, nativeQuery = true)
    int verifyVersionForUnchangedAmount(
            @Param("variantId") UUID variantId,
            @Param("expectedVersion") long expectedVersion
    );
}
