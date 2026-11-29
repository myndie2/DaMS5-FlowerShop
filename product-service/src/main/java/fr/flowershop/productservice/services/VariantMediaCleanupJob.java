package fr.flowershop.productservice.services;

import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("!test")
public class VariantMediaCleanupJob {
    private final VariantMediaCleanup cleanup;

    public VariantMediaCleanupJob(VariantMediaCleanup cleanup) {
        this.cleanup = cleanup;
    }

    @Scheduled(fixedDelayString = "${flowershop.images.cleanup-interval:PT1M}")
    public void retry() {
        cleanup.retryDue();
    }
}
