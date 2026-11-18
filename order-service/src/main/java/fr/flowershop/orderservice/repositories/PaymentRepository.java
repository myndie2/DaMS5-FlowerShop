package fr.flowershop.orderservice.repositories;

import fr.flowershop.orderservice.models.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
import java.util.List;
import fr.flowershop.orderservice.models.PaymentStatus;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    List<Payment> findByOrderIdAndStatus(UUID orderId, PaymentStatus status);
}

