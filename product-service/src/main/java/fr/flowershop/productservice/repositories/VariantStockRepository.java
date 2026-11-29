package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.VariantStock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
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

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT stock FROM VariantStock stock
            WHERE stock.variantId IN :variantIds
            ORDER BY stock.variantId ASC
            """)
    List<VariantStock> findAllByVariantIdInForUpdate(
            @Param("variantIds") List<UUID> variantIds
    );

    @Modifying
    @Query(value = """
            UPDATE variant_stocks
            SET quantity = quantity
            WHERE variant_id = :variantId
              AND version = :expectedVersion
            """, nativeQuery = true)
    int lockAtVersion(
            @Param("variantId") UUID variantId,
            @Param("expectedVersion") long expectedVersion
    );

    @Query(value = """
            SELECT COALESCE(SUM(item.quantity), 0)
            FROM stock_reservation_items item
            JOIN stock_reservations reservation ON reservation.order_id = item.order_id
            WHERE item.variant_id = :variantId AND reservation.status = 'RESERVED'
            """, nativeQuery = true)
    long findRestorableQuantity(@Param("variantId") UUID variantId);
}
