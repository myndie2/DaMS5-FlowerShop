package fr.flowershop.orderservice.repositories;

import fr.flowershop.orderservice.models.Delivery;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface DeliveryRepository extends JpaRepository<Delivery, UUID> {
    java.util.Optional<Delivery> findByOrderId(UUID orderId);
}

