package fr.flowershop.logservice.services;

import fr.flowershop.logservice.models.LogEntity;
import fr.flowershop.logservice.repositories.LogRepository;
import fr.flowershop.logservice.models.LogLevel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Map;
import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

@Service
public class LogService {

    private final LogRepository logRepository;

    public LogService(LogRepository logRepository) {
        this.logRepository = logRepository;
    }

    @Transactional
    public LogEntity save(LogEntity log) {
        int inserted = logRepository.insertIfAbsent(log.getId(), log.getTimestamp(), log.getService(), log.getLevel().name(), log.getMessage(), log.getEnvironment(), log.getTraceId());
        if (inserted == 0) {
            return logRepository.findById(log.getId())
                    .orElseThrow(() -> new IllegalStateException(
                            "Existing log not found"
                    ));
        }
        return log;
    }

    @Transactional
    public Map<String, Integer> saveBatch(List<LogEntity> logs) {
        int inserted = 0;
        for (LogEntity log : logs) {
            inserted += logRepository.insertIfAbsent(log.getId(), log.getTimestamp(), log.getService(), log.getLevel().name(), log.getMessage(), log.getEnvironment(), log.getTraceId());
        }
        return Map.of(
                "inserted", inserted,
                "duplicates", logs.size() - inserted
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
