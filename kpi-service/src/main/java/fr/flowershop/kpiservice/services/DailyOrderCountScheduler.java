package fr.flowershop.kpiservice.services;

import fr.flowershop.kpiservice.observability.KpiCollectionMetrics;
import fr.flowershop.kpiservice.observability.KpiCollectionMetrics.Family;

import java.time.LocalDate;
import java.time.ZoneId;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "kpi.orders.collection.enabled", havingValue = "true")
public class DailyOrderCountScheduler {

    private static final Logger LOGGER = LoggerFactory.getLogger(DailyOrderCountScheduler.class);

    private final DailyOrderCountCollector collector;
    private final DailyAverageBasketService averageBasketService;
    private final DailySalesRankingService salesRankingService;
    private final ZoneId businessZone;
    private final int daysToRefresh;
    private final KpiCollectionMetrics metrics;

    public DailyOrderCountScheduler(
            DailyOrderCountCollector collector,
            DailyAverageBasketService averageBasketService,
            DailySalesRankingService salesRankingService,
            KpiCollectionMetrics metrics,
            @Value("${kpi.orders.business-zone:Europe/Paris}") String businessZone,
            @Value("${kpi.orders.collection.days-to-refresh:3}") int daysToRefresh) {
        if (daysToRefresh < 1) {
            throw new IllegalArgumentException("days-to-refresh doit être supérieur ou égal à 1.");
        }
        this.collector = collector;
        this.businessZone = ZoneId.of(businessZone);
        this.daysToRefresh = daysToRefresh;
        this.averageBasketService = averageBasketService;
        this.salesRankingService = salesRankingService;
        this.metrics = metrics;
    }

    @Scheduled(fixedDelayString = "${kpi.orders.collection.delay:PT15M}")
    public void refreshRecentDays() {
        LocalDate today = LocalDate.now(businessZone);

        for (int offset = 0; offset < daysToRefresh; offset++) {
            LocalDate date = today.minusDays(offset);
            try {
                collect(Family.AVERAGE_BASKET, date, () -> averageBasketService.collect(date));
            } catch (RuntimeException exception) {
                LOGGER.warn("Échec de la collecte du panier moyen pour le {}", date, exception);
            }
            try {
                collect(Family.ORDERS, date, () -> collector.collect(date));
            } catch (RuntimeException exception) {
                LOGGER.warn("Échec de la collecte des commandes pour le {}", date, exception);
            }
            try {
                collect(Family.SALES, date, () -> salesRankingService.collect(date));
            } catch (RuntimeException exception) {
                LOGGER.warn("Échec de la collecte du classement des ventes pour le {}", date, exception);
            }
        }
    }

    private void collect(Family family, LocalDate date, Runnable collection) {
        try {
            metrics.record(family, collection);
        } catch (RuntimeException exception) {
            LOGGER.warn(
                    "Échec de collecte KPI : famille={}, jour={}, source=OrderService, type={}",
                    family, date, exception.getClass().getSimpleName());
        }
    }
}