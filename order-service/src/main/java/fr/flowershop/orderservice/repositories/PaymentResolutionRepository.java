package fr.flowershop.orderservice.repositories;

import fr.flowershop.orderservice.models.PaymentResolution;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface PaymentResolutionRepository extends JpaRepository<PaymentResolution, UUID> {
    List<PaymentResolution> findByOrderId(UUID orderId);
}
