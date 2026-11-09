package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.VariantAttribute;
import fr.flowershop.productservice.models.VariantAttributeId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface VariantAttributeRepository
        extends JpaRepository<VariantAttribute, VariantAttributeId> {

    List<VariantAttribute> findAllByIdVariantId(UUID variantId);

    List<VariantAttribute> findAllByIdVariantIdIn(List<UUID> variantIds);

    void deleteAllByIdVariantId(UUID variantId);

    boolean existsByIdAttributeId(UUID attributeId);

    @Query("""
            SELECT COUNT(va) > 0
            FROM VariantAttribute va, Variant v
            WHERE va.id.variantId = v.variantId
              AND va.id.attributeId = :attributeId
              AND v.active = true
              AND v.deletedAt IS NULL
            """)
    boolean existsByAttributeIdAndVariantActiveTrue(@Param("attributeId") UUID attributeId);
}
