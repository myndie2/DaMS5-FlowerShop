package fr.flowershop.logservice.services;

import fr.flowershop.logservice.models.LogEntity;
import fr.flowershop.logservice.repositories.LogRepository;
import fr.flowershop.logservice.models.LogLevel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class LogService {

    private final LogRepository logRepository;
    private final Counter storedLogs;
    private final Counter duplicateLogs;

    public LogService(LogRepository logRepository, MeterRegistry registry) {
        this.logRepository = logRepository;
        this.storedLogs = Counter.builder("flowershop.logs.stored").description("New logs committed to PostgreSQL").register(registry);
        this.duplicateLogs = Counter.builder("flowershop.logs.duplicates").description("Duplicate log deliveries successfully handled").register(registry);
    }

    @Transactional
    public LogEntity save(LogEntity log) {
        int inserted = logRepository.insertIfAbsent(log.getId(), log.getTimestamp(), log.getService(), log.getLevel().name(), log.getMessage(), log.getEnvironment(), log.getTraceId());
        if (inserted == 0) {
            LogEntity existing = logRepository.findById(log.getId())
                    .orElseThrow(() -> new IllegalStateException(
                            "Existing log not found"
                    ));

            incrementAfterCommit(duplicateLogs);
            return existing;
        }
        incrementAfterCommit(storedLogs);
        return log;
    }

    // Augmente le compteur uniquement si la transaction est validée.
    private void incrementAfterCommit(Counter counter) {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        counter.increment();
                    }
                }
        );
    }

    @Transactional(readOnly = true)
    public Page<LogEntity> search(String service, LogLevel level, String traceId, Instant startDate, Instant endDate, int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException(
                    "Page must be zero or positive"
            );
        }

        if (size < 1 || size > 100) {
            throw new IllegalArgumentException(
                    "Page size must be between 1 and 100"
            );
        }

        PageRequest pagination = PageRequest.of(
                page,
                size,
                Sort.by(Sort.Order.desc("timestamp"), Sort.Order.desc("id"))
        );

        return logRepository.search(service, level, traceId, startDate, endDate, pagination);
    }
}
