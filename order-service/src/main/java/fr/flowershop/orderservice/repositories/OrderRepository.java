package fr.flowershop.orderservice.repositories;

import fr.flowershop.orderservice.models.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import fr.flowershop.orderservice.models.OrderStatus;
import fr.flowershop.orderservice.models.PaymentResolution;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<Order, UUID>, JpaSpecificationExecutor<Order> {
    @EntityGraph(attributePaths = "items")
    Optional<Order> findByCustomerSubjectAndIdempotencyKey(String customerSubject, String idempotencyKey);

    @EntityGraph(attributePaths = "items")
    Optional<Order> findByIdAndCustomerSubject(UUID id, String customerSubject);

    @EntityGraph(attributePaths = "items")
    Optional<Order> findWithItemsById(UUID id);

    boolean existsByCustomerSubjectAndCartIdAndCartVersion(String customerSubject, UUID cartId, long cartVersion);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :id")
    Optional<Order> lockById(@Param("id") UUID id);

    @Query("select o.id from Order o where o.status in :statuses and o.expiresAt <= :now "
            + "and not exists (select r.paymentId from PaymentResolution r where r.orderId = o.id and r.state = :protectedState) "
            + "order by o.expiresAt, o.id")
    List<UUID> findExpiredIds(@Param("statuses") List<OrderStatus> statuses, @Param("now") Instant now,
            @Param("protectedState") PaymentResolution.State protectedState, Pageable pageable);

}

