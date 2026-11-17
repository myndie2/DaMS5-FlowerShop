package fr.flowershop.cartservice.services;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "cart.anonymous.cleanup.enabled",
        havingValue = "true", matchIfMissing = true)
public class AnonymousCartCleanupScheduler {
    private static final Logger LOGGER = LoggerFactory.getLogger(AnonymousCartCleanupScheduler.class);
    private final AnonymousCartCleanup cleanup;

    public AnonymousCartCleanupScheduler(AnonymousCartCleanup cleanup) {
        this.cleanup = cleanup;
    }

    @Scheduled(fixedDelayString = "${cart.anonymous.cleanup.interval:PT1H}",
            initialDelayString = "${cart.anonymous.cleanup.interval:PT1H}")
    public void purge() {
        int removed = cleanup.purgeExpired();
        if (removed > 0) {
            LOGGER.info("Removed {} expired anonymous carts", removed);
        }
    }
}
