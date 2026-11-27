package fr.flowershop.kpiservice.services;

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

    public DailyOrderCountScheduler(
            DailyOrderCountCollector collector,
            DailyAverageBasketService averageBasketService,
            DailySalesRankingService salesRankingService,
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
    }

    @Scheduled(fixedDelayString = "${kpi.orders.collection.delay:PT15M}")
    public void refreshRecentDays() {
        LocalDate today = LocalDate.now(businessZone);

        for (int offset = 0; offset < daysToRefresh; offset++) {
            LocalDate date = today.minusDays(offset);
            try {
                averageBasketService.collect(date);
            } catch (RuntimeException exception) {
                LOGGER.warn("Échec de la collecte du panier moyen pour le {}", date, exception);
            }
            try {
                collector.collect(date);
            } catch (RuntimeException exception) {
                LOGGER.warn("Échec de la collecte des commandes pour le {}", date, exception);
            }
            try {
                salesRankingService.collect(date);
            } catch (RuntimeException exception) {
                LOGGER.warn("Échec de la collecte du classement des ventes pour le {}", date, exception);
            }
        }
    }
}