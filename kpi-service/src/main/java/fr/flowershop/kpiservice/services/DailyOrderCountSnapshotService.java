package fr.flowershop.kpiservice.services;

import fr.flowershop.kpiservice.repositories.DailyOrderCountRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DailyOrderCountSnapshotService {

    private final DailyOrderCountRepository repository;

    public DailyOrderCountSnapshotService(DailyOrderCountRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public void saveSnapshot(LocalDate date, Map<String, Long> counts, Instant refreshedAt) {
        var timestamp = refreshedAt.atOffset(ZoneOffset.UTC);

        counts.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> repository.upsert(
                        date, entry.getKey(), entry.getValue(), timestamp));
    }
}