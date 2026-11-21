package fr.flowershop.orderservice.repositories;

import fr.flowershop.orderservice.models.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
import java.util.List;
import fr.flowershop.orderservice.models.PaymentStatus;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    java.util.Optional<Payment> findByStripeIntentId(String stripeIntentId);
    java.util.Optional<Payment> findByOrderIdAndAttemptKey(UUID orderId, String attemptKey);
    java.util.Optional<Payment> findByOrderIdAndStatusNot(UUID orderId, PaymentStatus status);
    List<Payment> findByOrderIdOrderByCreatedAtAscIdAsc(UUID orderId);
    List<Payment> findByOrderIdAndStatus(UUID orderId, PaymentStatus status);
}

