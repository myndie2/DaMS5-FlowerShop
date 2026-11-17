package fr.flowershop.orderservice.repositories;

import fr.flowershop.orderservice.models.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<Order, UUID> {
    Optional<Order> findByCustomerSubjectAndIdempotencyKey(String customerSubject, String idempotencyKey);

}

