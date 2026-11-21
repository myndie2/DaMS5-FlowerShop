package fr.flowershop.productservice.services;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "flowershop.stock-reservations.expiry-enabled",
        havingValue = "true", matchIfMissing = true)
public class StockReservationExpiryJob {
    private final StockReservationService service;
    private final int batchSize;

    public StockReservationExpiryJob(StockReservationService service,
            @Value("${flowershop.stock-reservations.expiry-batch-size:100}") int batchSize) {
        if (batchSize <= 0) {
            throw new IllegalArgumentException("Expiration batch size must be positive");
        }
        this.service = service;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${flowershop.stock-reservations.expiry-interval:PT30S}")
    public void expire() {
        service.expireBatch(batchSize);
    }
}
