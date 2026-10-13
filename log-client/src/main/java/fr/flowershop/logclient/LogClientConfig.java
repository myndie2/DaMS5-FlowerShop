package fr.flowershop.logclient;

import java.time.Duration;

public record LogClientConfig(int queueCapacity, int batchSize, Duration sendInterval) {

    // Vérifie les paramètres avant de créer la configuration.
    public LogClientConfig {
        if (queueCapacity <= 0) {
            throw new IllegalArgumentException(
                    "Queue capacity must be positive"
            );
        }

        if (batchSize <= 0 || batchSize > 100) {
            throw new IllegalArgumentException(
                    "Batch size must be between 1 and 100"
            );
        }

        if (sendInterval == null || sendInterval.isZero() || sendInterval.isNegative()) {
            throw new IllegalArgumentException(
                    "Send interval must be positive"
            );
        }
    }
}