package fr.flowershop.cartservice.services;

import fr.flowershop.cartservice.repositories.CartRepository;
import java.time.OffsetDateTime;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AnonymousCartCleanup {
    private final CartRepository carts;
    private final int batchSize;

    public AnonymousCartCleanup(CartRepository carts,
            @Value("${cart.anonymous.cleanup.batch-size:100}") int batchSize) {
        if (batchSize < 1 || batchSize > 1000) {
            throw new IllegalArgumentException("Cart cleanup batch size must be between 1 and 1000");
        }
        this.carts = carts;
        this.batchSize = batchSize;
    }

    @Transactional
    public int purgeExpired() {
        return carts.deleteExpiredAnonymous(OffsetDateTime.now(), batchSize);
    }
}
