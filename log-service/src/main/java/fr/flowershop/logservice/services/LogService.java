package fr.flowershop.logservice.services;

import fr.flowershop.logservice.models.LogEntity;
import fr.flowershop.logservice.repositories.LogRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Map;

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
}
