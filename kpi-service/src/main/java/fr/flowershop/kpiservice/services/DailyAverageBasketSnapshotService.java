package fr.flowershop.kpiservice.services;

import fr.flowershop.kpiservice.dto.DailyAverageBasket;
import fr.flowershop.kpiservice.models.AverageBasketTotals;
import fr.flowershop.kpiservice.repositories.DailyAverageBasketRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DailyAverageBasketSnapshotService {

    private final DailyAverageBasketRepository repository;

    public DailyAverageBasketSnapshotService(DailyAverageBasketRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public void saveSnapshot(
            LocalDate date, List<DailyAverageBasket> baskets, Instant startedAt) {
        if (repository.upsertSnapshot(date, startedAt.atOffset(ZoneOffset.UTC)) == 0) {
            return;
        }

        var totals = new HashMap<String, AverageBasketTotals>();
        for (DailyAverageBasket basket : baskets) {
            totals.put(basket.currency(),
                    new AverageBasketTotals(basket.paidOrderCount(), basket.itemsTotalCents()));
        }

        repository.findById(date).orElseThrow().replaceTotals(totals);
    }
}