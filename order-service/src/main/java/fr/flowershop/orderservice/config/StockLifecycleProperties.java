package fr.flowershop.orderservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import java.time.Duration;

@ConfigurationProperties("flowershop.orders.stock")
public record StockLifecycleProperties(boolean enabled, boolean schedulerEnabled, Duration leaseDuration,
                                        Duration retryDelay, int maxAttempts, int batchSize) {
    public StockLifecycleProperties {
        if (leaseDuration == null) { leaseDuration = Duration.ofSeconds(30); }
        if (retryDelay == null) { retryDelay = Duration.ofSeconds(10); }
        if (maxAttempts == 0) { maxAttempts = 8; }
        if (batchSize == 0) { batchSize = 20; }
        if (leaseDuration.compareTo(Duration.ofSeconds(5)) < 0 || leaseDuration.compareTo(Duration.ofMinutes(5)) > 0
                || retryDelay.compareTo(Duration.ofSeconds(1)) < 0 || retryDelay.compareTo(Duration.ofMinutes(5)) > 0
                || maxAttempts < 1 || maxAttempts > 100 || batchSize < 1 || batchSize > 100) {
            throw new IllegalArgumentException("Configuration du cycle de stock invalide.");
        }
    }
}
