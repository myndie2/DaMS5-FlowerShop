package fr.flowershop.orderservice.services;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Component
@ConditionalOnProperty(prefix = "flowershop.orders.stock", name = {"enabled", "scheduler-enabled"}, havingValue = "true")
public class StockLifecycleJobs {
    private static final Logger LOGGER = LoggerFactory.getLogger(StockLifecycleJobs.class);
    private final OrderLifecycleService lifecycle;

    public StockLifecycleJobs(OrderLifecycleService lifecycle) { this.lifecycle = lifecycle; }

    @Scheduled(fixedDelayString = "${flowershop.orders.stock.poll-delay:PT5S}")
    public void run() {
        try {
            lifecycle.expireDueOrders();
            lifecycle.reconcileDueStock();
        } catch (RuntimeException error) {
            // Aucun contenu de requête, jeton ou message distant dans le journal.
            LOGGER.warn("order_stock_job_failed error_type={}", error.getClass().getSimpleName());
        }
    }
}
