package fr.flowershop.orderservice.repositories;

import fr.flowershop.orderservice.models.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<Order, UUID> {
    @EntityGraph(attributePaths = "items")
    Optional<Order> findByCustomerSubjectAndIdempotencyKey(String customerSubject, String idempotencyKey);

    @EntityGraph(attributePaths = "items")
    Optional<Order> findByIdAndCustomerSubject(UUID id, String customerSubject);

    boolean existsByCustomerSubjectAndCartIdAndCartVersion(String customerSubject, UUID cartId, long cartVersion);

}

