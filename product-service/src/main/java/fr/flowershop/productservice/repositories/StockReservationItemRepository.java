package fr.flowershop.productservice.repositories;

import fr.flowershop.productservice.models.StockReservationItem;
import fr.flowershop.productservice.models.StockReservationItemId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface StockReservationItemRepository
        extends JpaRepository<StockReservationItem, StockReservationItemId> {

    List<StockReservationItem> findAllByIdOrderIdOrderByIdVariantIdAsc(UUID orderId);

    List<StockReservationItem> findAllByIdVariantIdOrderByIdOrderIdAsc(UUID variantId);
}
