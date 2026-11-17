package fr.flowershop.cartservice.repositories;

import fr.flowershop.cartservice.models.CartItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface CartItemRepository extends JpaRepository<CartItem, UUID> {

    Optional<CartItem> findByCartCartIdAndVariantId(UUID cartId, UUID variantId);
}
