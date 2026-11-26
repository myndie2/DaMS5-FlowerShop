package fr.flowershop.kpiservice.services;

import fr.flowershop.kpiservice.dto.DailyOrderKpi;
import fr.flowershop.kpiservice.models.DailyOrderCount;
import fr.flowershop.kpiservice.repositories.DailyOrderCountRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class DailyOrderKpiService {

    private static final Set<String> EXPECTED_STATUSES = Set.of(
            "PAID", "CANCELLED", "EXPIRED", "PENDING_PAYMENT", "PENDING_STOCK");

    private final DailyOrderCountRepository repository;

    public DailyOrderKpiService(DailyOrderCountRepository repository) {
        this.repository = repository;
    }

    public List<DailyOrderKpi> findByDateRange(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("La date de fin précède la date de début.");
        }

        var countsByDate = repository
                .findById_BusinessDateBetweenOrderById_BusinessDateAscId_StatusAsc(from, to)
                .stream()
                .collect(Collectors.groupingBy(DailyOrderCount::getBusinessDate));

        return from.datesUntil(to.plusDays(1))
                .map(date -> summarize(date, countsByDate.getOrDefault(date, List.of())))
                .toList();
    }

    private static DailyOrderKpi summarize(LocalDate date, List<DailyOrderCount> rows) {
        Map<String, Long> counts = rows.stream().collect(Collectors.toUnmodifiableMap(
                DailyOrderCount::getStatus, DailyOrderCount::getCount));

        if (!counts.keySet().equals(EXPECTED_STATUSES)) {
            return new DailyOrderKpi(date, null, Map.of(), null, null, null);
        }

        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        return new DailyOrderKpi(
                date,
                total,
                counts,
                percentage(counts.get("PAID"), total),
                percentage(counts.get("EXPIRED"), total),
                rows.getFirst().getRefreshedAt());
    }

    private static BigDecimal percentage(long count, long total) {
        if (total == 0) {
            return null;
        }
        return BigDecimal.valueOf(count)
                .movePointRight(2)
                .divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
    }
}