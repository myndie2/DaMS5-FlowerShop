package fr.flowershop.orderservice.repositories;

import fr.flowershop.orderservice.models.Refund;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface RefundRepository extends JpaRepository<Refund, UUID> {
    java.util.Optional<Refund> findByStripeRefundId(String stripeRefundId);
    java.util.List<Refund> findByOrderIdOrderByCreatedAtAscIdAsc(UUID orderId);
}

