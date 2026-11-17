package fr.flowershop.cartservice.repositories;

import fr.flowershop.cartservice.models.Cart;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.OffsetDateTime;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface CartRepository extends JpaRepository<Cart, UUID> {

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            DELETE FROM carts WHERE cart_id IN (
                SELECT cart_id FROM carts
                WHERE user_subject LIKE 'anonymous:%'
                  AND anonymous_expires_at <= :cutoff
                ORDER BY anonymous_expires_at, cart_id
                LIMIT :batchSize
                FOR UPDATE SKIP LOCKED
            )
            """, nativeQuery = true)
    int deleteExpiredAnonymous(@Param("cutoff") OffsetDateTime cutoff,
                               @Param("batchSize") int batchSize);

    @EntityGraph(attributePaths = "items")
    Optional<Cart> findByUserSubject(String userSubject);
}
